package cn.iocoder.yudao.module.trade.dal.mysql.delivery;


import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.expresstemplate.DeliveryExpressTemplatePageReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DeliveryExpressTemplateMapper extends BaseMapperX<DeliveryExpressTemplateDO> {

    default PageResult<DeliveryExpressTemplateDO> selectPage(DeliveryExpressTemplatePageReqVO reqVO) {
        return selectPage(reqVO, new LambdaQueryWrapperX<DeliveryExpressTemplateDO>()
                .eqIfPresent(DeliveryExpressTemplateDO::getMerchantId, reqVO.getMerchantId())
                .likeIfPresent(DeliveryExpressTemplateDO::getName, reqVO.getName())
                .eqIfPresent(DeliveryExpressTemplateDO::getChargeMode, reqVO.getChargeMode())
                .betweenIfPresent(DeliveryExpressTemplateDO::getCreateTime, reqVO.getCreateTime())
                .orderByAsc(DeliveryExpressTemplateDO::getSort));
    }

    @Select("""
            SELECT t.* FROM trade_delivery_express_template t
            JOIN trade_merchant_shipping_card c
              ON c.id = t.billing_card_id AND c.tenant_id = t.tenant_id AND c.merchant_id = t.merchant_id
            WHERE t.tenant_id = #{tenantId} AND t.merchant_id = #{merchantId}
              AND t.deleted = 0 AND c.deleted = 0 AND t.charge_mode IN (1, 2, 3)
              AND c.default_device_id IS NOT NULL AND TRIM(c.monthly_card) <> ''
              AND TRIM(c.sender_name) <> '' AND TRIM(c.sender_phone) <> ''
              AND TRIM(c.sender_province) <> '' AND TRIM(c.sender_city) <> ''
              AND TRIM(c.sender_district) <> '' AND TRIM(c.sender_address) <> ''
            ORDER BY t.sort, t.id
            """)
    List<DeliveryExpressTemplateDO> selectAssignableByMerchant(@Param("tenantId") Long tenantId,
                                                              @Param("merchantId") Long merchantId);

    default DeliveryExpressTemplateDO lockById(Long id) {
        return selectOne(new LambdaQueryWrapperX<DeliveryExpressTemplateDO>()
                .eq(DeliveryExpressTemplateDO::getId, id).last("FOR UPDATE"));
    }

    default DeliveryExpressTemplateDO selectByName(Long merchantId, String name) {
        return selectOne(DeliveryExpressTemplateDO::getMerchantId, merchantId, DeliveryExpressTemplateDO::getName, name);
    }

}
