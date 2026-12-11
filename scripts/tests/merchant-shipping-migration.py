"""From repository root: python3 scripts/tests/merchant-shipping-migration.py [mysql options]."""
import re
import subprocess
import sys
from pathlib import Path
from uuid import uuid4

client = ["mysql", "--no-defaults", *sys.argv[1:], "--batch", "--skip-column-names"]
directory = Path("sql/mysql")


def query(sql, database=None):
    return subprocess.check_output(client + ([database] if database else []) + ["-e", sql],
                                   text=True).strip()


def statements(path):
    # Reproduce the plan runner: every semicolon ends a statement, even inside a routine.
    return [s.strip() for s in path.read_text().split(";") if s.strip()]


cards = statements(directory / "V20261211_03__merchant_shipping_cards.sql")
origin = statements(directory / "V20261211_04__trade_order_shipping_origin.sql")
preflight = statements(directory / "manual/merchant_shipping_schema_preflight.sql")
dump = Path("db/yudao.sql").read_text()
logistics = (directory / "trade_logistics.sql").read_text()


def create_fixture(run):
    # Use the application's actual schema and revert the template to its pre-upgrade shape.
    for table, source in [
        ("trade_delivery_express_template", dump), ("trade_delivery_express_template_charge", dump),
        ("trade_delivery_express_template_free", dump), ("trade_order_sub", dump),
        ("trade_merchant_logistics_config", logistics), ("trade_logistics_print_device", logistics),
    ]:
        ddl = re.search(r"CREATE TABLE (?:IF NOT EXISTS )?`" + table + r"`\s*\(.*?\n\)[^;]*;", source, re.S)
        run(ddl.group())
    run("""ALTER TABLE trade_delivery_express_template DROP INDEX idx_template_merchant,
           DROP merchant_id, DROP billing_card_id, DROP sender_city""")
    run("""CREATE TABLE product_spu (id bigint PRIMARY KEY, tenant_id bigint, merchant_id bigint,
           delivery_template_id bigint, deleted bit DEFAULT 0)""")
    run("""INSERT INTO product_spu VALUES (1,1,3,10,0),(2,1,4,10,0),(3,1,3,10,0),(4,2,3,11,0),
           (5,2,3,10,0),(6,1,4,10,1),(7,1,NULL,10,0),(8,1,3,12,0),(9,1,3,90,0)""")
    run("""INSERT INTO trade_delivery_express_template(id,name,charge_mode,tenant_id)
           VALUES (10,'Shared',1,1),(11,'Other tenant',2,2),(12,'Owned',1,1)""")
    run("""INSERT INTO trade_delivery_express_template_charge
           (template_id,area_ids,charge_mode,start_count,start_price,extra_count,extra_price,tenant_id,deleted)
           VALUES (10,'1',1,1,500,1,120,1,0),(10,'1',1,1,500,1,120,1,0),(10,'2',1,1,99,1,99,1,1)""")
    run("""INSERT INTO trade_delivery_express_template_free(template_id,area_ids,free_count,free_price,tenant_id)
           VALUES (10,'2',3,2000,1),(10,'2',3,2000,1)""")
    run("""INSERT INTO trade_merchant_logistics_config(tenant_id,merchant_id,monthly_card,sender_city)
           VALUES (1,3,'fixtureEncryptedCard','Emei'),(2,3,'fixtureEncryptedCard','Fengqing')""")
    run("""INSERT INTO trade_order_sub(order_id,no,user_id,merchant_id,status,product_count)
           VALUES (1,'legacy',1,3,1,1)""")


def verify(run):
    assert run("SELECT COUNT(*) FROM trade_merchant_shipping_card") == "2"
    assert run("SELECT COUNT(*) FROM trade_delivery_express_template") == "6"
    assert run("""SELECT GROUP_CONCAT(delivery_template_id ORDER BY id) FROM product_spu""") == "91,92,91,93,10,10,10,12,90"
    assert run("""SELECT GROUP_CONCAT(CONCAT(t.id, '/', t.merchant_id, '/', COALESCE(c.sender_city,'-')) ORDER BY t.id)
                  FROM trade_delivery_express_template t LEFT JOIN trade_merchant_shipping_card c
                  ON c.id=t.billing_card_id AND c.tenant_id=t.tenant_id AND c.merchant_id=t.merchant_id
                  WHERE t.id>=12""") == "12/3/-,91/3/Emei,92/4/-,93/3/Fengqing"
    assert run("""SELECT COUNT(*) FROM trade_delivery_express_template WHERE id=92 AND billing_card_id IS NULL""") == "1"
    for table, prices in [("charge", "area_ids='1' AND start_price=500 AND extra_price=120 AND start_count=1 AND extra_count=1"),
                          ("free", "area_ids='2' AND free_price=2000 AND free_count=3")]:
        result = run(f"""SELECT template_id, COUNT(*), SUM({prices}) FROM trade_delivery_express_template_{table}
                     WHERE deleted=0 GROUP BY template_id ORDER BY template_id""")
        assert result == "10\t2\t2\n91\t2\t2\n92\t2\t2", result
    assert run("SELECT shipping_card_id IS NULL FROM trade_order_sub WHERE no='legacy'") == "1"
    assert run("""SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
                  WHERE table_schema=DATABASE() AND table_name='trade_order_sub'
                  AND index_name='uk_trade_order_sub_origin' AND non_unique=0""") == "order_id,merchant_id,shipping_card_id"
    assert all(run(q) == "" for q in preflight)


def exercise(scenario):
    database = "shipping_test_" + uuid4().hex
    query("CREATE DATABASE " + database)

    def run(sql):
        return query(sql, database)  # Fresh connection for every SQL-plan step.

    try:
        create_fixture(run)
        if scenario == "clean":
            run(cards[0])
        else:
            # The original script may already have created/imported cards before CREATE PROCEDURE failed.
            run(cards[1])
            run(cards[2])
            run("UPDATE trade_merchant_shipping_card SET status='VERIFIED' WHERE tenant_id=1")
            run("ALTER TABLE trade_delivery_express_template ADD COLUMN merchant_id bigint")
            run("""ALTER TABLE trade_order_sub ADD COLUMN shipping_card_id bigint,
                   DROP INDEX uk_trade_order_sub_order_merchant""")
            for check in preflight:
                generated = run(check)
                assert generated and "ADD COLUMN merchant_id " not in generated
                assert "ADD COLUMN shipping_card_id " not in generated and "DROP INDEX" not in generated
                run(generated)
        run("UPDATE trade_delivery_express_template SET merchant_id=3 WHERE id=12")
        for step in cards[1:]:
            run(step)
            if scenario in ("charge", "free") and step.startswith("INSERT INTO trade_delivery_express_template_" + scenario):
                break
        if scenario == "clean":
            for step in origin:
                run(step)
            verify(run)
        initial_cards = run("SELECT id, tenant_id, status FROM trade_merchant_shipping_card ORDER BY id")
        for _ in range(2):
            for step in cards[1:]:
                run(step)
            verify(run)
            assert run("SELECT id, tenant_id, status FROM trade_merchant_shipping_card ORDER BY id") == initial_cards
            expected = "PENDING" if scenario == "clean" else "VERIFIED"
            assert run("SELECT status FROM trade_merchant_shipping_card WHERE tenant_id=1") == expected
            assert run("SELECT status FROM trade_merchant_shipping_card WHERE tenant_id=2") == "PENDING"
        print(scenario, "upgrade and replay passed")
    finally:
        query("DROP DATABASE " + database)


for scenario in ("clean", "charge", "free"):
    exercise(scenario)
