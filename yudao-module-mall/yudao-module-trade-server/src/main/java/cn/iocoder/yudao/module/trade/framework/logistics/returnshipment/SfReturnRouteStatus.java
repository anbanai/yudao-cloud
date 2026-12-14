package cn.iocoder.yudao.module.trade.framework.logistics.returnshipment;

import cn.iocoder.yudao.module.trade.enums.aftersale.ReturnShipmentStatusEnum;

/** 顺丰主动查询与路由推送共用的一级状态映射。 */
public final class SfReturnRouteStatus {

    private SfReturnRouteStatus() {
    }

    public static String resolve(String firstStatusName, String opCode) {
        return switch (firstStatusName == null ? "" : firstStatusName.trim()) {
            case "待揽收", "待取件" -> ReturnShipmentStatusEnum.PICKUP_PENDING.name();
            case "已揽收", "已收件" -> ReturnShipmentStatusEnum.PICKED_UP.name();
            case "运输中", "运送中", "派送中" -> ReturnShipmentStatusEnum.IN_TRANSIT.name();
            case "已签收", "已送达" -> ReturnShipmentStatusEnum.DELIVERED.name();
            case "异常", "问题件", "拒收" -> ReturnShipmentStatusEnum.EXCEPTION.name();
            default -> switch (opCode == null ? "" : opCode.trim()) {
                case "54" -> ReturnShipmentStatusEnum.PICKED_UP.name();
                case "655" -> ReturnShipmentStatusEnum.PICKUP_PENDING.name();
                default -> null;
            };
        };
    }
}
