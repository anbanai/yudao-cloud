package cn.iocoder.yudao.module.trade.service.delivery;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateChargeDO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.expresstemplate.DeliveryExpressTemplateChargeBaseVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.expresstemplate.DeliveryExpressTemplateCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.expresstemplate.DeliveryExpressTemplateUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateChargeMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateFreeMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import cn.iocoder.yudao.module.trade.service.logistics.MerchantShippingCardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DeliveryExpressTemplateServiceImplTest {

    private final DeliveryExpressTemplateServiceImpl service = new DeliveryExpressTemplateServiceImpl();
    private final DeliveryExpressTemplateMapper templates = mock(DeliveryExpressTemplateMapper.class);
    private final DeliveryExpressTemplateChargeMapper charges = mock(DeliveryExpressTemplateChargeMapper.class);
    private final DeliveryExpressTemplateFreeMapper frees = mock(DeliveryExpressTemplateFreeMapper.class);
    private final MerchantShippingCardService cards = mock(MerchantShippingCardService.class);
    private final ProductSpuApi products = mock(ProductSpuApi.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "expressTemplateMapper", templates);
        ReflectionTestUtils.setField(service, "expressTemplateChargeMapper", charges);
        ReflectionTestUtils.setField(service, "expressTemplateFreeMapper", frees);
        ReflectionTestUtils.setField(service, "shippingCards", cards);
        ReflectionTestUtils.setField(service, "productSpuApi", products);
        when(cards.getForTemplateSelection(6L, 4L))
                .thenReturn(new MerchantShippingCardDO().setId(4L).setMerchantId(6L).setSenderCity("乐山"));
    }

    @Test
    void supportsProductArea_usesSameRegionalRulesAsSettlement() {
        var spu = new ProductSpuRespDTO().setId(8L).setDeliveryTypes(List.of(1)).setDeliveryTemplateId(12L);
        when(products.validateSpuList(List.of(8L))).thenReturn(CommonResult.success(List.of(spu)));
        when(templates.selectById(12L)).thenReturn(new DeliveryExpressTemplateDO().setId(12L).setChargeMode(1));
        when(charges.selectByTemplateIds(List.of(12L))).thenReturn(List.of(
                new DeliveryExpressTemplateChargeDO().setTemplateId(12L).setAreaIds(List.of(110000))));

        assertThat(service.supportsProductArea(8L, 110105)).isTrue();
        assertThat(service.supportsProductArea(8L, 810000)).isFalse();
        spu.setDeliveryTypes(List.of(2));
        assertThat(service.supportsProductArea(8L, 110105)).isFalse();
    }

    @Test
    void update_rejectsAssigningReferencedSharedTemplateToOneMerchant() {
        when(templates.lockById(12L)).thenReturn(new DeliveryExpressTemplateDO().setId(12L));
        when(products.getTemplateUsage(List.of(12L))).thenReturn(CommonResult.success(Map.of(12L, 219L)));

        assertThatThrownBy(() -> service.updateDeliveryExpressTemplate(updateRequest()))
                .isInstanceOf(ServiceException.class).hasMessageContaining("历史共享模板仍有关联商品");

        verify(templates, never()).updateById(any(DeliveryExpressTemplateDO.class));
        verifyNoInteractions(charges, frees);
    }

    @Test
    void update_allowsAssigningUnusedSharedTemplate() {
        when(templates.lockById(12L)).thenReturn(new DeliveryExpressTemplateDO().setId(12L));
        when(products.getTemplateUsage(List.of(12L))).thenReturn(CommonResult.success(Map.of()));

        service.updateDeliveryExpressTemplate(updateRequest());

        var saved = ArgumentCaptor.forClass(DeliveryExpressTemplateDO.class);
        verify(templates).updateById(saved.capture());
        assertThat(saved.getValue().getMerchantId()).isEqualTo(6L);
        assertThat(saved.getValue().getBillingCardId()).isEqualTo(4L);
    }

    @Test
    void update_allowsEditingReferencedMerchantTemplateAndChangingItsCard() {
        when(templates.lockById(12L)).thenReturn(new DeliveryExpressTemplateDO()
                .setId(12L).setMerchantId(6L).setBillingCardId(3L));

        service.updateDeliveryExpressTemplate(updateRequest());

        var saved = ArgumentCaptor.forClass(DeliveryExpressTemplateDO.class);
        verify(templates).updateById(saved.capture());
        assertThat(saved.getValue().getId()).isEqualTo(12L);
        assertThat(saved.getValue().getBillingCardId()).isEqualTo(4L);
        assertThat(saved.getValue().getSenderCity()).isEqualTo("乐山");
        verifyNoInteractions(products);
    }

    @Test
    void update_rejectsMovingMerchantTemplateToAnotherMerchant() {
        when(templates.lockById(12L)).thenReturn(new DeliveryExpressTemplateDO().setId(12L).setMerchantId(7L));

        assertThatThrownBy(() -> service.updateDeliveryExpressTemplate(updateRequest()))
                .isInstanceOf(ServiceException.class).hasMessageContaining("不能变更模板所属商家");

        verify(templates, never()).updateById(any(DeliveryExpressTemplateDO.class));
        verifyNoInteractions(charges, frees);
    }

    @Test
    void create_savesNewMerchantTemplateWithItsOwnCardAndRules() {
        var request = new DeliveryExpressTemplateCreateReqVO();
        request.setMerchantId(6L);
        request.setBillingCardId(4L);
        request.setName("新增乐山模板");
        request.setChargeMode(1);
        request.setSort(0);
        request.setCharges(List.of(charge()));
        request.setFrees(List.of());
        doAnswer(invocation -> {
            invocation.getArgument(0, DeliveryExpressTemplateDO.class).setId(20L);
            return 1;
        }).when(templates).insert(any(DeliveryExpressTemplateDO.class));

        assertThat(service.createDeliveryExpressTemplate(request)).isEqualTo(20L);

        var saved = ArgumentCaptor.forClass(DeliveryExpressTemplateDO.class);
        verify(templates).insert(saved.capture());
        assertThat(saved.getValue().getMerchantId()).isEqualTo(6L);
        assertThat(saved.getValue().getBillingCardId()).isEqualTo(4L);
        assertThat(saved.getValue().getSenderCity()).isEqualTo("乐山");
        verify(charges).insertBatch(argThat(rows -> rows.size() == 1 && rows.stream().allMatch(rule ->
                rule.getId() == null && rule.getTemplateId().equals(20L) && rule.getStartPrice() == 800)));
        verifyNoInteractions(products);
    }

    private static DeliveryExpressTemplateUpdateReqVO updateRequest() {
        var request = new DeliveryExpressTemplateUpdateReqVO();
        request.setId(12L);
        request.setMerchantId(6L);
        request.setBillingCardId(4L);
        request.setName("全国配送");
        request.setChargeMode(1);
        request.setSort(0);
        request.setCharges(List.of(charge()));
        request.setFrees(List.of());
        return request;
    }

    private static DeliveryExpressTemplateChargeBaseVO charge() {
        return new DeliveryExpressTemplateChargeBaseVO().setAreaIds(List.of(110000))
                .setStartCount(1D).setStartPrice(800).setExtraCount(1D).setExtraPrice(200);
    }
}
