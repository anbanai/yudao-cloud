#!/usr/bin/env bash
# 从仓库根目录运行。连接参数原样传给 mysql。
set -euo pipefail

db="sf_waybill_retry_test_$$_${RANDOM}"
client=(mysql --no-defaults "$@" --batch --skip-column-names)
migration=sql/mysql/V20261201_01__sf_waybill_retry_fields.sql
"${client[@]}" -e "CREATE DATABASE $db"
trap '"${client[@]}" -e "DROP DATABASE $db"' EXIT
run_sql() { "${client[@]}" "$db" "$@"; }

run_sql <<'SQL'
CREATE TABLE trade_logistics_waybill (id bigint PRIMARY KEY, template_code varchar(64));
INSERT INTO trade_logistics_waybill VALUES (1, 'old-template');
SQL
run_sql < "$migration"
[[ $(run_sql -e "SELECT creation_rejected+0, create_request_snapshot IS NULL, template_code
                 FROM trade_logistics_waybill WHERE id=1 FOR UPDATE") == $'0\t1\told-template' ]]

run_sql -e "UPDATE trade_logistics_waybill SET creation_rejected=1, create_request_snapshot='saved',
            template_code=REPEAT('a', 96) WHERE id=1"
run_sql < "$migration"
[[ $(run_sql -e "SELECT creation_rejected+0, create_request_snapshot, LENGTH(template_code)
                 FROM trade_logistics_waybill WHERE id=1") == $'1\tsaved\t96' ]]
echo "SF waybill retry migration passed"
