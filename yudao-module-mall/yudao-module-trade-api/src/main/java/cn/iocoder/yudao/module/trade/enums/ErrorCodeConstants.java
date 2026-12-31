package cn.iocoder.yudao.module.trade.enums;

import cn.iocoder.yudao.framework.common.exception.ErrorCode;

/**
 * Trade 错误码枚举类
 * trade 系统，使用 1-011-000-000 段
 *
 * @author LeeYan9
 * @since 2022-08-26
 */
public interface ErrorCodeConstants {

    // ========== Order 模块 1-011-000-000 ==========
    ErrorCode ORDER_ITEM_NOT_FOUND = new ErrorCode(1_011_000_010, "交易订单项不存在");
    ErrorCode ORDER_NOT_FOUND = new ErrorCode(1_011_000_011, "交易订单不存在");
    ErrorCode ORDER_ITEM_UPDATE_AFTER_SALE_STATUS_FAIL = new ErrorCode(1_011_000_012, "交易订单项更新售后状态失败，请重试");
    ErrorCode ORDER_UPDATE_PAID_STATUS_NOT_UNPAID = new ErrorCode(1_011_000_013, "交易订单更新支付状态失败，订单不是【未支付】状态");
    ErrorCode ORDER_UPDATE_PAID_FAIL_PAY_ORDER_ID_ERROR = new ErrorCode(1_011_000_014, "交易订单更新支付状态失败，支付单编号不匹配");
    ErrorCode ORDER_UPDATE_PAID_FAIL_PAY_ORDER_STATUS_NOT_SUCCESS = new ErrorCode(1_011_000_015, "交易订单更新支付状态失败，支付单状态不是【支付成功】状态");
    ErrorCode ORDER_UPDATE_PAID_FAIL_PAY_PRICE_NOT_MATCH = new ErrorCode(1_011_000_016, "交易订单更新支付状态失败，支付单金额不匹配");
    ErrorCode ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED = new ErrorCode(1_011_000_017, "交易订单发货失败，订单不是【待发货】状态");
    ErrorCode ORDER_RECEIVE_FAIL_STATUS_NOT_DELIVERED = new ErrorCode(1_011_000_018, "交易订单收货失败，订单不是【待收货】状态");
    ErrorCode ORDER_COMMENT_FAIL_STATUS_NOT_COMPLETED = new ErrorCode(1_011_000_019, "创建交易订单项的评价失败，订单不是【已完成】状态");
    ErrorCode ORDER_COMMENT_STATUS_NOT_FALSE = new ErrorCode(1_011_000_020, "创建交易订单项的评价失败，订单已评价");
    ErrorCode ORDER_DELIVERY_FAIL_REFUND_STATUS_NOT_NONE = new ErrorCode(1_011_000_021, "交易订单发货失败，订单已退款或部分退款");
    ErrorCode ORDER_DELIVERY_FAIL_COMBINATION_RECORD_STATUS_NOT_SUCCESS = new ErrorCode(1_011_000_022, "交易订单发货失败，拼团未成功");
    ErrorCode ORDER_DELIVERY_FAIL_BARGAIN_RECORD_STATUS_NOT_SUCCESS = new ErrorCode(1_011_000_023, "交易订单发货失败，砍价未成功");
    ErrorCode ORDER_DELIVERY_FAIL_DELIVERY_TYPE_NOT_EXPRESS = new ErrorCode(1_011_000_024, "交易订单发货失败，发货类型不是快递");
    ErrorCode ORDER_DELIVERY_FAIL_SUB_ORDER_REQUIRED = new ErrorCode(1_011_000_041, "交易订单发货失败，多商家订单必须指定商家履约订单");
    ErrorCode ORDER_CANCEL_FAIL_STATUS_NOT_UNPAID = new ErrorCode(1_011_000_025, "交易订单取消失败，订单不是【待支付】状态");
    ErrorCode ORDER_UPDATE_PRICE_FAIL_PAID = new ErrorCode(1_011_000_026, "支付订单调价失败，原因：支付订单已付款,不能调价");
    ErrorCode ORDER_UPDATE_PRICE_FAIL_ALREADY = new ErrorCode(1_011_000_027, "支付订单调价失败，原因：已经修改过价格");
    ErrorCode ORDER_UPDATE_PRICE_FAIL_PRICE_ERROR = new ErrorCode(1_011_000_028, "支付订单调价失败，原因：调整后支付价格不能小于 0.01 元");
    ErrorCode ORDER_DELETE_FAIL_STATUS_NOT_CANCEL = new ErrorCode(1_011_000_029, "交易订单删除失败，订单不是【已取消】状态");
    ErrorCode ORDER_RECEIVE_FAIL_DELIVERY_TYPE_NOT_PICK_UP = new ErrorCode(1_011_000_030, "交易订单自提失败，收货方式不是【用户自提】");
    ErrorCode ORDER_UPDATE_ADDRESS_FAIL_STATUS_NOT_DELIVERED = new ErrorCode(1_011_000_031, "交易订单修改收货地址失败，原因：订单不是【待发货】状态");
    ErrorCode ORDER_REMARK_LOCKED = new ErrorCode(1_011_000_053, "包裹已开始制单或订单状态已变更，无法修改备注");
    ErrorCode ORDER_AFTER_SALE_REOPEN_DENIED = new ErrorCode(1_011_000_054, "仅售后期已过且有可申请商品的已完成订单才能重新开放售后");
    ErrorCode ORDER_UPDATE_ADDRESS_FAIL_SHIPMENT_STARTED = new ErrorCode(1_011_000_050, "已有运单或包裹已发货，不能修改收货地址");
    ErrorCode ORDER_UPDATE_PRICE_FAIL_STATUS = new ErrorCode(1_011_000_051, "仅待支付订单可以调价");
    ErrorCode ORDER_CREATE_FAIL_EXIST_UNPAID = new ErrorCode(1_011_000_032, "交易订单创建失败，原因：存在未付款订单");
    ErrorCode ORDER_CANCEL_PAID_FAIL = new ErrorCode(1_011_000_033, "交易订单取消支付失败，原因：订单不是【{}】状态");
    ErrorCode ORDER_UPDATE_PAID_ORDER_REFUNDED_FAIL_REFUND_NOT_FOUND = new ErrorCode(1_011_000_034, "交易订单更新支付订单退款状态失败，原因：退款单不存在");
    ErrorCode ORDER_UPDATE_PAID_ORDER_REFUNDED_FAIL_REFUND_STATUS_NOT_SUCCESS = new ErrorCode(1_011_000_035, "交易订单更新支付订单退款状态失败，原因：退款单状态不是【退款成功】");
    ErrorCode ORDER_PICK_UP_FAIL_NOT_VERIFY_USER = new ErrorCode(1_011_000_036, "交易订单自提失败，原因：你没有核销该门店订单的权限");
    ErrorCode ORDER_PICK_UP_FAIL_COMBINATION_NOT_SUCCESS = new ErrorCode(1_011_000_037, "交易订单自提失败，原因：商品拼团记录不是【成功】状态");
    ErrorCode ORDER_CREATE_FAIL_INSUFFICIENT_USER_POINTS = new ErrorCode(1_011_000_038, "交易订单创建失败，原因：用户积分不足");
    ErrorCode ORDER_PICK_UP_FAIL_STATUS_NOT_UNDELIVERED = new ErrorCode(1_011_000_039, "交易订单自提失败，订单不是【待核销】状态");
    ErrorCode ORDER_CREATE_PRICE_CHANGED = new ErrorCode(1_011_000_040, "订单价格或积分抵扣已变化，请重新确认");
    ErrorCode ORDER_CREATE_MERCHANT_REQUIRED = new ErrorCode(1_011_000_042, "交易订单创建失败，商品缺少有效商家归属，请先完成数据迁移");
    ErrorCode ORDER_ADMIN_CANCEL_FAIL_STATUS = new ErrorCode(1_011_000_043, "运营取消失败，订单当前状态不允许取消");
    ErrorCode ORDER_REFUND_FAIL_NOT_PAID = new ErrorCode(1_011_000_044, "订单尚未支付，不能退款");
    ErrorCode ORDER_REFUND_FAIL_AMOUNT_EXCEEDS_REMAINING = new ErrorCode(1_011_000_045, "退款金额超过订单剩余可退金额");
    ErrorCode ORDER_REFUND_FAIL_ALREADY_CANCELLED = new ErrorCode(1_011_000_046, "订单已取消，请勿重复退款");
    ErrorCode ORDER_REFUND_FAIL_INVALID_ALLOCATION = new ErrorCode(1_011_000_052, "取消失败，商家子单信息不完整或实付合计与订单不符，请核对后重试");
    ErrorCode ORDER_DELIVERY_FAIL_LOGISTICS_NO_INVALID = new ErrorCode(1_011_000_047, "物流单号不能为空，且只能包含英文字母、数字和连字符");
    ErrorCode ORDER_COMMENT_FAIL_ITEM_AFTER_SALE = new ErrorCode(1_011_000_048, "商品正在售后或已退款，无法评价");

    ErrorCode ORDER_RESHIPMENT_DENIED = new ErrorCode(1_011_000_055, "仅已发货或已完成的原快递包裹可以补寄");
    ErrorCode ORDER_RESHIPMENT_DUPLICATE = new ErrorCode(1_011_000_056, "本订单中已存在该快递公司和单号：{}");
    ErrorCode ORDER_RESHIPMENT_NOT_FOUND = new ErrorCode(1_011_000_057, "补寄包裹不存在或已撤销");

    // ========== After Sale 模块 1-011-000-100 ==========
    ErrorCode AFTER_SALE_NOT_FOUND = new ErrorCode(1_011_000_100, "售后单不存在");
    ErrorCode AFTER_SALE_CREATE_FAIL_REFUND_PRICE_ERROR = new ErrorCode(1_011_000_101, "申请退款金额错误");
    ErrorCode AFTER_SALE_CREATE_FAIL_ORDER_STATUS_CANCELED = new ErrorCode(1_011_000_102, "订单已关闭，无法申请售后");
    ErrorCode AFTER_SALE_CREATE_FAIL_ORDER_STATUS_NO_PAID = new ErrorCode(1_011_000_103, "订单未支付，无法申请售后");
    ErrorCode AFTER_SALE_CREATE_FAIL_ORDER_STATUS_NO_DELIVERED = new ErrorCode(1_011_000_104, "订单未发货，无法申请【退货退款】售后");
    ErrorCode AFTER_SALE_CREATE_FAIL_ORDER_ITEM_APPLIED = new ErrorCode(1_011_000_105, "订单项已申请售后，无法重复申请");
    ErrorCode AFTER_SALE_CREATE_FAIL_EXPIRED = new ErrorCode(1_011_000_130, "该订单已超过售后申请期限，如有需要请联系客服");
    ErrorCode AFTER_SALE_AUDIT_FAIL_STATUS_NOT_APPLY = new ErrorCode(1_011_000_106, "审批失败，售后状态不处于审批中");
    ErrorCode AFTER_SALE_UPDATE_STATUS_FAIL = new ErrorCode(1_011_000_107, "操作售后单失败，请刷新后重试");
    ErrorCode AFTER_SALE_DELIVERY_FAIL_STATUS_NOT_SELLER_AGREE = new ErrorCode(1_011_000_108, "退货失败，售后单状态不处于【待买家退货】");
    ErrorCode AFTER_SALE_CONFIRM_FAIL_STATUS_NOT_BUYER_DELIVERY = new ErrorCode(1_011_000_109, "确认收货失败，售后单状态不处于【待确认收货】");
    ErrorCode AFTER_SALE_REFUND_FAIL_STATUS_NOT_WAIT_REFUND = new ErrorCode(1_011_000_110, "退款失败，售后单状态不是【待退款】");
    ErrorCode AFTER_SALE_REFUND_FAIL_REFUND_NOT_FOUND = new ErrorCode(1_011_000_111, "退款失败，退款单不存在");
    ErrorCode AFTER_SALE_REFUND_FAIL_REFUND_NOT_SUCCESS_OR_FAILURE = new ErrorCode(1_011_000_112, "退款失败，退款单未退款");
    ErrorCode AFTER_SALE_REFUND_FAIL_REFUND_PRICE_NOT_MATCH = new ErrorCode(1_011_000_113, "退款失败，退款金额不匹配");
    ErrorCode AFTER_SALE_REFUND_FAIL_REFUND_ORDER_ID_ERROR = new ErrorCode(1_011_000_114, "退款失败，退款单不匹配");
    ErrorCode AFTER_SALE_CANCEL_FAIL_STATUS_NOT_APPLY_OR_AGREE_OR_BUYER_DELIVERY =
            new ErrorCode(1_011_000_115, "取消售后单失败，售后单状态不是【待审核】或【卖家同意】或【商家待收货】");
    ErrorCode AFTER_SALE_CREATE_FAIL_ORDER_STATUS_COMBINATION_IN_PROGRESS = new ErrorCode(1_011_000_116, "订单拼团中，无法申请售后");
    ErrorCode RETURN_SHIPMENT_PROVIDER_UNAVAILABLE = new ErrorCode(1_011_000_117, "当前暂不支持上门取件，请填写其他物流单号");
    ErrorCode RETURN_SHIPMENT_ALREADY_EXISTS = new ErrorCode(1_011_000_118, "该售后单已存在退货物流单");
    ErrorCode RETURN_SHIPMENT_ADDRESS_INVALID = new ErrorCode(1_011_000_119, "取件地址无效或不属于当前用户");
    ErrorCode RETURN_SHIPMENT_CORRECTION_INVALID = new ErrorCode(1_011_000_125, "仅可更正待商家收货的手工运单，请刷新核对原单号并填写原因");
    ErrorCode RETURN_SHIPMENT_TRACE_QUERY_FAILED = new ErrorCode(1_011_000_126, "暂时无法查询承运商轨迹，请稍后重试");
    ErrorCode RETURN_SHIPMENT_WEIGHT_INVALID = new ErrorCode(1_011_000_120, "包裹重量不符合服务商要求");
    ErrorCode RETURN_SHIPMENT_APPOINTMENT_INVALID = new ErrorCode(1_011_000_121, "预约取件时间无效");
    ErrorCode RETURN_SHIPMENT_CANCEL_NOT_ALLOWED = new ErrorCode(1_011_000_122, "当前退货物流状态不允许取消");
    ErrorCode RETURN_SHIPMENT_CANCEL_UNCONFIRMED = new ErrorCode(1_011_000_127, "顺丰取件撤单未确认，请稍后重试或联系客服");
    ErrorCode RETURN_SHIPMENT_REFUND_FEE_NOT_READY = new ErrorCode(1_011_000_123, "退货运费尚未确认，暂不能退款");
    ErrorCode RETURN_SHIPMENT_REFUND_FEE_EXCEEDS_REFUND = new ErrorCode(1_011_000_124, "退货运费超过可退款金额，暂不能退款");
    ErrorCode RETURN_SHIPMENT_ORIGINAL_PARCEL_NOT_RECEIVED = new ErrorCode(1_011_000_128, "原包裹签收后才可预约上门取件");
    ErrorCode RETURN_SHIPMENT_ORIGINAL_PARCEL_RETURNING = new ErrorCode(1_011_000_129, "原包裹已走原单退回，请通过原运单跟进，无需另约取件");
    ErrorCode AFTER_SALE_CREATE_FAIL_ORDER_ITEM_NOT_RECEIVED = new ErrorCode(1_011_000_131, "订单商品签收后才可申请换货");
    ErrorCode AFTER_SALE_EXCHANGE_SHIPMENT_FAIL_STATUS = new ErrorCode(1_011_000_132, "仅商家确认收到旧件后才能登记换货运单");
    ErrorCode AFTER_SALE_EXCHANGE_RECEIVE_FAIL_STATUS = new ErrorCode(1_011_000_133, "仅待买家收货的换货售后可确认收货");

    // ========== Cart 模块 1-011-002-000 ==========
    ErrorCode CARD_ITEM_NOT_FOUND = new ErrorCode(1_011_002_000, "购物车项不存在");

    // ========== Price 相关 1-011-003-000 ============
    ErrorCode PRICE_CALCULATE_PAY_PRICE_ILLEGAL = new ErrorCode(1_011_003_000, "支付价格计算异常，原因：价格小于等于 0");
    ErrorCode PRODUCT_PURCHASE_LIMIT_REACHED = new ErrorCode(1_011_003_001, "当前商品不满足购买条件或已超过累计限购数量");
    ErrorCode PRICE_CALCULATE_COUPON_NOT_MATCH_NORMAL_ORDER = new ErrorCode(1_011_003_002, "参与秒杀、拼团、砍价的营销商品，无法使用优惠劵");
    ErrorCode PRICE_CALCULATE_SECKILL_TOTAL_LIMIT_COUNT = new ErrorCode(1_011_003_003, "参与秒杀的商品，超过了秒杀总限购数量");
    ErrorCode PRICE_CALCULATE_POINT_TOTAL_LIMIT_COUNT = new ErrorCode(1_011_003_004, "参与积分活动的商品，超过了积分活动商品总限购数量");
    ErrorCode PRICE_CALCULATE_DELIVERY_PRICE_TYPE_ILLEGAL = new ErrorCode(1_011_003_005, "计算快递运费异常，配送方式不匹配");
    ErrorCode PRICE_CALCULATE_COUPON_CAN_NOT_USE = new ErrorCode(1_011_003_006, "该优惠劵无法使用，原因：{}」");
    ErrorCode PRICE_CALCULATE_DELIVERY_AREA_UNSUPPORTED = new ErrorCode(1_011_003_007, "当前订单暂不支持配送至该地区，请更换收货地址");
    ErrorCode PRICE_CALCULATE_DELIVERY_PRICE_TEMPLATE_NOT_FOUND = new ErrorCode(1_011_003_008, "暂时无法计算运费，请联系客服");

    // ========== 物流 Express 模块 1-011-004-000 ==========
    ErrorCode EXPRESS_NOT_EXISTS = new ErrorCode(1_011_004_000, "快递公司不存在");
    ErrorCode EXPRESS_CODE_DUPLICATE = new ErrorCode(1_011_004_001, "已经存在该编码的快递公司");
    ErrorCode EXPRESS_CLIENT_NOT_PROVIDE = new ErrorCode(1_011_004_002, "需要接入快递服务商，比如【快递100】");
    ErrorCode EXPRESS_STATUS_NOT_ENABLE = new ErrorCode(1_011_004_003, "快递公司未启用");

    ErrorCode EXPRESS_API_QUERY_ERROR = new ErrorCode(1_011_004_101, "快递查询接口异常");
    ErrorCode EXPRESS_API_QUERY_FAILED = new ErrorCode(1_011_004_102, "快递查询返回失败，原因：{}");

    // ========== 微信物流助手 1-011-004-200 ==========
    ErrorCode ORDER_WECHAT_RECEIPT_UNCONFIRMED = new ErrorCode(1_011_004_211, "微信侧尚未确认收货，请在微信确认后刷新");
    ErrorCode ORDER_WECHAT_SHIPPING_RETRY_UNAVAILABLE = new ErrorCode(1_011_004_212, "当前订单没有可重试的微信发货任务");
    ErrorCode WECHAT_LOGISTICS_CONFIG_NOT_EXISTS = new ErrorCode(1_011_004_200, "微信物流助手配置不存在");
    ErrorCode WECHAT_LOGISTICS_CONFIG_INVALID = new ErrorCode(1_011_004_201, "微信物流助手配置不完整");
    ErrorCode WECHAT_LOGISTICS_ACCOUNT_NOT_AVAILABLE = new ErrorCode(1_011_004_202, "微信物流助手没有可用的顺丰账号");
    ErrorCode WECHAT_LOGISTICS_OPENID_NOT_EXISTS = new ErrorCode(1_011_004_203, "订单不是微信小程序支付或缺少 openid");
    ErrorCode WECHAT_LOGISTICS_WAYBILL_NOT_EXISTS = new ErrorCode(1_011_004_204, "微信物流助手运单不存在");
    ErrorCode WECHAT_LOGISTICS_WAYBILL_ALREADY_EXISTS = new ErrorCode(1_011_004_205, "订单已经创建微信物流运单");
    ErrorCode WECHAT_LOGISTICS_WAYBILL_UNKNOWN = new ErrorCode(1_011_004_206, "微信物流订单状态未知，请先查询后重试");
    ErrorCode WECHAT_LOGISTICS_PRINT_NOT_PENDING = new ErrorCode(1_011_004_207, "微信物流运单不是待确认打印状态");
    ErrorCode WECHAT_LOGISTICS_ORDER_NOT_UNDELIVERED = new ErrorCode(1_011_004_208, "订单不是待发货状态");
    ErrorCode WECHAT_LOGISTICS_WAYBILL_NOT_CREATED = new ErrorCode(1_011_004_209, "微信物流运单尚未创建成功，不能确认打印");
    ErrorCode WECHAT_LOGISTICS_CREATE_DISABLED = new ErrorCode(1_011_004_210, "微信物流新建面单已停用，请使用顺丰直连打单");

    // ========== 顺丰直连打单 1-011-004-300 ==========
    ErrorCode LOGISTICS_ACCOUNT_NOT_EXISTS = new ErrorCode(1_011_004_300, "顺丰物流账号不存在");
    ErrorCode LOGISTICS_ACCOUNT_DISABLED = new ErrorCode(1_011_004_301, "顺丰物流账号未启用");
    ErrorCode LOGISTICS_DEVICE_NOT_EXISTS = new ErrorCode(1_011_004_302, "打印设备不存在");
    ErrorCode LOGISTICS_DEVICE_AUTH_FAILED = new ErrorCode(1_011_004_303, "PrintBridge 设备认证失败");
    ErrorCode LOGISTICS_PRINT_TASK_NOT_EXISTS = new ErrorCode(1_011_004_304, "打印任务不存在");
    ErrorCode LOGISTICS_PRINT_TASK_INVALID_STATE = new ErrorCode(1_011_004_305, "打印任务状态不允许当前操作");
    ErrorCode LOGISTICS_RECEIVER_INCOMPLETE = new ErrorCode(1_011_004_350, "收件资料不完整，请补全收件人、电话、地区和详细地址");
    ErrorCode LOGISTICS_WAYBILL_NOT_EXISTS = new ErrorCode(1_011_004_306, "顺丰运单不存在");
    ErrorCode LOGISTICS_WAYBILL_ALREADY_EXISTS = new ErrorCode(1_011_004_307, "订单已经存在有效顺丰运单");
    ErrorCode LOGISTICS_SF_API_FAILED = new ErrorCode(1_011_004_308, "调用顺丰开放平台失败：{}");
    ErrorCode LOGISTICS_LABEL_INVALID = new ErrorCode(1_011_004_309, "顺丰面单不符合 100x150 mm 规范：{}");
    ErrorCode LOGISTICS_PRIVATE_STORAGE_REQUIRED = new ErrorCode(1_011_004_310,
            "请在文件配置中设置支持 HTTPS 临时签名的私有默认存储");
    ErrorCode LOGISTICS_DEVICE_NOT_READY = new ErrorCode(1_011_004_311, "打印工作站尚未连接");
    ErrorCode LOGISTICS_CONFIGURATION_INVALID = new ErrorCode(1_011_004_312, "物流服务端配置不完整：{}");
    ErrorCode LOGISTICS_DEVICE_ENROLLMENT_PENDING = new ErrorCode(1_011_004_313,
            "PrintBridge 配置已生成，请导入刚下载的文件并等待设备连接");
    ErrorCode TRADE_MERCHANT_LOGISTICS_CONFIG_NOT_EXISTS = new ErrorCode(1_011_004_314, "商家物流配置不存在");
    ErrorCode TRADE_MERCHANT_MONTHLY_CARD_NOT_CONFIGURED = new ErrorCode(1_011_004_315, "商家未配置顺丰月结卡：{}");
    ErrorCode LOGISTICS_SF_MANUAL_DELIVERY_NOT_ALLOWED = new ErrorCode(1_011_004_316, "顺丰必须通过顺丰打单流程发货");

    ErrorCode TRADE_MERCHANT_SF_CONFIG_INVALID = new ErrorCode(1_011_004_317, "商家顺丰发货设置：{}");
    ErrorCode LOGISTICS_DEVICE_MERCHANT_INVALID = new ErrorCode(1_011_004_318, "打印工作站名称商家不存在或已停用");

    // ========== 物流 Template 模块 1-011-005-000 ==========
    ErrorCode EXPRESS_TEMPLATE_NAME_DUPLICATE = new ErrorCode(1_011_005_000, "已经存在该运费模板名");
    ErrorCode EXPRESS_TEMPLATE_RULES_MISSING = new ErrorCode(1_011_005_002, "请至少设置一条计费或包邮规则");
    ErrorCode EXPRESS_TEMPLATE_AREA_DUPLICATE = new ErrorCode(1_011_005_003, "同一地区不能重复设置同类运费规则");
    ErrorCode EXPRESS_TEMPLATE_NOT_EXISTS = new ErrorCode(1_011_005_001, "运费模板不存在");

    // ==========  物流 PICK_UP 模块 1-011-006-000 ==========
    ErrorCode PICK_UP_STORE_NOT_EXISTS = new ErrorCode(1_011_006_000, "自提门店不存在");
    ErrorCode PICK_UP_STORE_STAFF_NOT_EXISTS = new ErrorCode(1_011_006_000, "自提门店店员不存在");

    // ========== 分销用户 模块 1-011-007-000 ==========
    ErrorCode BROKERAGE_USER_NOT_EXISTS = new ErrorCode(1_011_007_000, "分销用户不存在");
    ErrorCode BROKERAGE_USER_FROZEN_PRICE_NOT_ENOUGH = new ErrorCode(1_011_007_001, "用户冻结佣金({})数量不足");
    ErrorCode BROKERAGE_BIND_SELF = new ErrorCode(1_011_007_002, "不能绑定自己");
    ErrorCode BROKERAGE_BIND_USER_NOT_ENABLED = new ErrorCode(1_011_007_003, "绑定用户没有推广资格");
    ErrorCode BROKERAGE_BIND_CONDITION_ADMIN = new ErrorCode(1_011_007_004, "仅可在后台绑定推广员");
    ErrorCode BROKERAGE_BIND_MODE_REGISTER = new ErrorCode(1_011_007_005, "只有在注册时可以绑定");
    ErrorCode BROKERAGE_BIND_OVERRIDE = new ErrorCode(1_011_007_006, "已绑定了推广人");
    ErrorCode BROKERAGE_BIND_LOOP = new ErrorCode(1_011_007_007, "下级不能绑定自己的上级");
    ErrorCode BROKERAGE_USER_LEVEL_NOT_SUPPORT = new ErrorCode(1_011_007_008, "目前只支持 level 小于等于 2");
    ErrorCode BROKERAGE_CREATE_USER_EXISTS = new ErrorCode(1_011_007_009, "分销用户已存在");

    // ========== 分销提现 模块 1-011-008-000 ==========
    ErrorCode BROKERAGE_WITHDRAW_NOT_EXISTS = new ErrorCode(1_011_008_000, "佣金提现记录不存在");
    ErrorCode BROKERAGE_WITHDRAW_STATUS_NOT_AUDITING = new ErrorCode(1_011_008_001, "佣金提现记录状态不是审核中");
    ErrorCode BROKERAGE_WITHDRAW_MIN_PRICE = new ErrorCode(1_011_008_002, "提现金额不能低于 {} 元");
    ErrorCode BROKERAGE_WITHDRAW_USER_BALANCE_NOT_ENOUGH = new ErrorCode(1_011_008_003, "您当前最多可提现 {} 元");
    ErrorCode BROKERAGE_WITHDRAW_UPDATE_STATUS_FAIL_PAY_TRANSFER_ID_ERROR = new ErrorCode(1_011_008_005, "提现单更新转账状态失败，转账单不匹配");
    ErrorCode BROKERAGE_WITHDRAW_UPDATE_STATUS_FAIL_PAY_TRANSFER_STATUS_NOT_SUCCESS_OR_CLOSED = new ErrorCode(1_011_008_006, "提现单更新转账状态失败，转账单状态不是成功或关闭状态");
    ErrorCode BROKERAGE_WITHDRAW_UPDATE_STATUS_FAIL_PAY_PRICE_NOT_MATCH = new ErrorCode(1_011_008_007, "提现单更新转账状态失败，转账单金额不匹配");
    ErrorCode BROKERAGE_WITHDRAW_UPDATE_STATUS_FAIL_PAY_MERCHANT_EXISTS = new ErrorCode(1_011_008_008, "提现单更新转账状态失败，转账单的商户订单不匹配");
    ErrorCode BROKERAGE_WITHDRAW_UPDATE_STATUS_FAIL_PAY_CHANNEL_NOT_MATCH = new ErrorCode(1_011_008_009, "提现单更新转账状态失败，转账渠道不匹配");

}
