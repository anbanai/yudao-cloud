CREATE TABLE IF NOT EXISTS trade_order_reshipment (
    id bigint NOT NULL AUTO_INCREMENT COMMENT '补寄包裹编号',
    order_id bigint NOT NULL COMMENT '原订单编号',
    sub_order_id bigint DEFAULT NULL COMMENT '原履约单编号，历史未拆单订单为空',
    logistics_id bigint NOT NULL COMMENT '快递公司编号',
    logistics_name varchar(128) NOT NULL COMMENT '快递公司名称快照',
    logistics_no varchar(64) NOT NULL COMMENT '补寄物流单号',
    creator varchar(64) DEFAULT '' COMMENT '创建者',
    create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updater varchar(64) DEFAULT '' COMMENT '更新者',
    update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted bit NOT NULL DEFAULT b'0' COMMENT '是否撤销',
    tenant_id bigint NOT NULL DEFAULT 0 COMMENT '租户编号',
    PRIMARY KEY (id),
    KEY idx_reshipment_order (order_id, deleted, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单补寄包裹';
