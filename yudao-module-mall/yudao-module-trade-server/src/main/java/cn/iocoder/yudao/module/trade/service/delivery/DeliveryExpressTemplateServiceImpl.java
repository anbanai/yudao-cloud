package cn.iocoder.yudao.module.trade.service.delivery;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.trade.service.logistics.MerchantShippingCardService;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.TRADE_MERCHANT_SF_CONFIG_INVALID;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.util.ObjectUtil;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.collection.CollectionUtils;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.expresstemplate.*;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateChargeDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateFreeDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateChargeMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateFreeMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.service.delivery.bo.DeliveryExpressTemplateRespBO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import jakarta.annotation.Resource;
import java.util.*;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.*;
import static cn.iocoder.yudao.module.trade.convert.delivery.DeliveryExpressTemplateConvert.INSTANCE;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.EXPRESS_TEMPLATE_NAME_DUPLICATE;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.EXPRESS_TEMPLATE_NOT_EXISTS;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.EXPRESS_TEMPLATE_RULES_MISSING;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.EXPRESS_TEMPLATE_AREA_DUPLICATE;

/**
 * 快递运费模板 Service 实现类
 *
 * @author jason
 */
@Service
@Validated
public class DeliveryExpressTemplateServiceImpl implements DeliveryExpressTemplateService {

    @Resource
    private MerchantShippingCardService shippingCards;
    @Resource
    private ProductSpuApi productSpuApi;
    @Resource
    private DeliveryExpressTemplateMapper expressTemplateMapper;
    @Resource
    private DeliveryExpressTemplateChargeMapper expressTemplateChargeMapper;
    @Resource
    private DeliveryExpressTemplateFreeMapper expressTemplateFreeMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createDeliveryExpressTemplate(DeliveryExpressTemplateCreateReqVO createReqVO) {
        // 校验模板名是否唯一
        validateTemplateNameUnique(createReqVO.getMerchantId(), createReqVO.getName(), null);
        validateRules(createReqVO.getCharges(), createReqVO.getFrees());

        // 插入
        DeliveryExpressTemplateDO template = INSTANCE.convert(createReqVO);
        template.setSenderCity(shippingCards.getForTemplateSelection(createReqVO.getMerchantId(), createReqVO.getBillingCardId()).getSenderCity());
        expressTemplateMapper.insert(template);
        // 插入运费模板计费表
        if (CollUtil.isNotEmpty(createReqVO.getCharges())) {
            rejectSuppliedRuleIds(createReqVO.getCharges().stream().map(DeliveryExpressTemplateChargeBaseVO::getId).toList());
            expressTemplateChargeMapper.insertBatch(
                    INSTANCE.convertTemplateChargeList(template.getId(), createReqVO.getChargeMode(), createReqVO.getCharges())
            );
        }
        // 插入运费模板包邮表
        if (CollUtil.isNotEmpty(createReqVO.getFrees())) {
            rejectSuppliedRuleIds(createReqVO.getFrees().stream().map(DeliveryExpressTemplateFreeBaseVO::getId).toList());
            expressTemplateFreeMapper.insertBatch(
                    INSTANCE.convertTemplateFreeList(template.getId(), createReqVO.getFrees())
            );
        }
        return template.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateDeliveryExpressTemplate(DeliveryExpressTemplateUpdateReqVO updateReqVO) {
        // 校验存在
        DeliveryExpressTemplateDO original = lockTemplate(updateReqVO.getId());
        if (original.getMerchantId() != null && !original.getMerchantId().equals(updateReqVO.getMerchantId())) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "不能变更模板所属商家");
        }
        if (original.getMerchantId() == null
                && productSpuApi.getTemplateUsage(List.of(original.getId())).getCheckedData()
                        .getOrDefault(original.getId(), 0L) > 0) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID,
                    "历史共享模板仍有关联商品，请复制为商家模板后在商品中更换");
        }
        String senderCity = shippingCards.getForTemplateSelection(updateReqVO.getMerchantId(), updateReqVO.getBillingCardId()).getSenderCity();
        // 校验模板名是否唯一
        validateTemplateNameUnique(updateReqVO.getMerchantId(), updateReqVO.getName(), updateReqVO.getId());
        validateRules(updateReqVO.getCharges(), updateReqVO.getFrees());

        // 更新运费从表
        updateExpressTemplateCharge(updateReqVO.getId(), updateReqVO.getChargeMode(), updateReqVO.getCharges());
        // 更新包邮从表
        updateExpressTemplateFree(updateReqVO.getId(), updateReqVO.getFrees());
        // 更新模板主表
        DeliveryExpressTemplateDO updateObj = INSTANCE.convert(updateReqVO);
        updateObj.setSenderCity(senderCity);
        expressTemplateMapper.updateById(updateObj);
    }

    static void validateRules(List<DeliveryExpressTemplateChargeBaseVO> charges, List<DeliveryExpressTemplateFreeBaseVO> frees) {
        if (CollUtil.isEmpty(charges) && CollUtil.isEmpty(frees)) {
            throw exception(EXPRESS_TEMPLATE_RULES_MISSING);
        }
        if (CollUtil.isNotEmpty(charges)) {
            validateDistinctAreas(charges.stream().map(DeliveryExpressTemplateChargeBaseVO::getAreaIds).toList());
        }
        if (CollUtil.isNotEmpty(frees)) {
            validateDistinctAreas(frees.stream().map(DeliveryExpressTemplateFreeBaseVO::getAreaIds).toList());
        }
    }

    private static void rejectSuppliedRuleIds(List<Long> ids) {
        if (ids.stream().anyMatch(Objects::nonNull)) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "新增运费规则不能指定已有规则编号");
        }
    }

    private static void validateDistinctAreas(List<List<Integer>> areaGroups) {
        Set<Integer> seen = new HashSet<>();
        for (List<Integer> areas : areaGroups) {
            for (Integer area : areas) {
                if (!seen.add(area)) {
                    throw exception(EXPRESS_TEMPLATE_AREA_DUPLICATE);
                }
            }
        }
    }

    private void updateExpressTemplateFree(Long templateId, List<DeliveryExpressTemplateFreeBaseVO> frees) {
        // 第一步，对比新老数据，获得添加、修改、删除的列表
        List<DeliveryExpressTemplateFreeDO> oldList = expressTemplateFreeMapper.selectListByTemplateId(templateId);
        List<DeliveryExpressTemplateFreeDO> newList = INSTANCE.convertTemplateFreeList(templateId, frees);
        List<List<DeliveryExpressTemplateFreeDO>> diffList = CollectionUtils.diffList(oldList, newList,
                (oldVal, newVal) -> ObjectUtil.equal(oldVal.getId(), newVal.getId()));

        // 第二步，批量添加、修改、删除
        if (CollUtil.isNotEmpty(diffList.get(0))) {
            rejectSuppliedRuleIds(diffList.get(0).stream().map(DeliveryExpressTemplateFreeDO::getId).toList());
            expressTemplateFreeMapper.insertBatch(diffList.get(0));
        }
        if (CollUtil.isNotEmpty(diffList.get(1))) {
            expressTemplateFreeMapper.updateBatch(diffList.get(1));
        }
        if (CollUtil.isNotEmpty(diffList.get(2))) {
            expressTemplateFreeMapper.deleteByIds(convertList(diffList.get(2), DeliveryExpressTemplateFreeDO::getId));
        }
    }

    private void updateExpressTemplateCharge(Long templateId, Integer chargeMode, List<DeliveryExpressTemplateChargeBaseVO> charges) {
        // 第一步，对比新老数据，获得添加、修改、删除的列表
        List<DeliveryExpressTemplateChargeDO> oldList = expressTemplateChargeMapper.selectListByTemplateId(templateId);
        List<DeliveryExpressTemplateChargeDO> newList = INSTANCE.convertTemplateChargeList(templateId, chargeMode, charges);
        List<List<DeliveryExpressTemplateChargeDO>> diffList = diffList(oldList, newList, (oldVal, newVal) -> {
            boolean same = ObjectUtil.equal(oldVal.getId(), newVal.getId());
            if (same) {
                newVal.setChargeMode(chargeMode); // 更新下收费模式
            }
            return same;
        });

        // 第二步，批量添加、修改、删除
        if (CollUtil.isNotEmpty(diffList.get(0))) {
            rejectSuppliedRuleIds(diffList.get(0).stream().map(DeliveryExpressTemplateChargeDO::getId).toList());
            expressTemplateChargeMapper.insertBatch(diffList.get(0));
        }
        if (CollUtil.isNotEmpty(diffList.get(1))) {
            expressTemplateChargeMapper.updateBatch(diffList.get(1));
        }
        if (CollUtil.isNotEmpty(diffList.get(2))) {
            expressTemplateChargeMapper.deleteByIds(convertList(diffList.get(2), DeliveryExpressTemplateChargeDO::getId));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteDeliveryExpressTemplate(Long id) {
        // 校验存在
        lockTemplate(id);
        if (productSpuApi.getTemplateUsage(List.of(id)).getCheckedData().getOrDefault(id, 0L) > 0) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "该模板仍有关联商品，请先更换商品模板");
        }

        // 删除主表
        expressTemplateMapper.deleteById(id);
        // 删除运费从表
        expressTemplateChargeMapper.deleteByTemplateId(id);
        // 删除包邮从表
        expressTemplateFreeMapper.deleteByTemplateId(id);
    }

    /**
     * 校验运费模板名是否唯一
     *
     * @param name 模板名称
     * @param id   运费模板编号,可以为 null
     */
    private void validateTemplateNameUnique(Long merchantId, String name, Long id) {
        DeliveryExpressTemplateDO template = expressTemplateMapper.selectByName(merchantId, name);
        if (template == null) {
            return;
        }
        // 如果 id 为空
        if (id == null) {
            throw exception(EXPRESS_TEMPLATE_NAME_DUPLICATE);
        }
        if (!template.getId().equals(id)) {
            throw exception(EXPRESS_TEMPLATE_NAME_DUPLICATE);
        }
    }

    @Override
    public List<DeliveryExpressTemplateDO> listByMerchant(Long merchantId) {
        return expressTemplateMapper.selectAssignableByMerchant(TenantContextHolder.getRequiredTenantId(), merchantId);
    }

    private DeliveryExpressTemplateDO lockTemplate(Long id) {
        DeliveryExpressTemplateDO template = expressTemplateMapper.lockById(id);
        if (template == null) {
            throw exception(EXPRESS_TEMPLATE_NOT_EXISTS);
        }
        return template;
    }

    @Override
    public DeliveryExpressTemplateDetailRespVO getDeliveryExpressTemplate(Long id) {
        List<DeliveryExpressTemplateChargeDO> chargeList = expressTemplateChargeMapper.selectListByTemplateId(id);
        List<DeliveryExpressTemplateFreeDO> freeList = expressTemplateFreeMapper.selectListByTemplateId(id);
        DeliveryExpressTemplateDO template = validateDeliveryExpressTemplate(id);
        return INSTANCE.convert(template, chargeList, freeList);
    }

    @Override
    public List<DeliveryExpressTemplateDO> getDeliveryExpressTemplateList(Collection<Long> ids) {
        return expressTemplateMapper.selectByIds(ids);
    }

    @Override
    public List<DeliveryExpressTemplateDO> getDeliveryExpressTemplateList() {
        return expressTemplateMapper.selectList();
    }

    @Override
    public PageResult<DeliveryExpressTemplateRespVO> getDeliveryExpressTemplatePage(DeliveryExpressTemplatePageReqVO pageReqVO) {
        PageResult<DeliveryExpressTemplateDO> pageResult = expressTemplateMapper.selectPage(pageReqVO);
        var page = INSTANCE.convertPage(pageResult);
        if (!page.getList().isEmpty()) {
            var counts = productSpuApi.getTemplateUsage(page.getList().stream().map(DeliveryExpressTemplateRespVO::getId).toList()).getCheckedData();
            page.getList().forEach(row -> row.setProductCount(counts.getOrDefault(row.getId(), 0L)));
        }
        return page;
    }

    @Override
    public DeliveryExpressTemplateDO validateDeliveryExpressTemplate(Long templateId) {
        DeliveryExpressTemplateDO template = expressTemplateMapper.selectById(templateId);
        if (template == null) {
            throw exception(EXPRESS_TEMPLATE_NOT_EXISTS);
        }
        return template;
    }

    @Override
    public boolean supportsProductArea(Long spuId, Integer areaId) {
        var spu = productSpuApi.validateSpuList(List.of(spuId)).getCheckedData().get(0);
        if (!CollUtil.contains(spu.getDeliveryTypes(), DeliveryTypeEnum.EXPRESS.getType())) {
            return false;
        }
        Long templateId = spu.getDeliveryTemplateId();
        if (templateId == null) {
            throw exception(EXPRESS_TEMPLATE_NOT_EXISTS);
        }
        var template = validateDeliveryExpressTemplate(templateId);
        return matchTemplates(List.of(templateId), areaId, List.of(template)).containsKey(templateId);
    }

    @Override
    public Map<Long, DeliveryExpressTemplateRespBO> getExpressTemplateMapByIdsAndArea(Collection<Long> ids, Integer areaId) {
        Assert.notNull(areaId, "区域编号 {} 不能为空", areaId);
        // 查询 template 数组
        if (CollUtil.isEmpty(ids)) {
            return Collections.emptyMap();
        }
        return matchTemplates(ids, areaId, expressTemplateMapper.selectByIds(ids));
    }

    private Map<Long, DeliveryExpressTemplateRespBO> matchTemplates(Collection<Long> ids, Integer areaId,
                                                                    List<DeliveryExpressTemplateDO> templateList) {
        // 查询 templateCharge 数组
        List<DeliveryExpressTemplateChargeDO> chargeList = expressTemplateChargeMapper.selectByTemplateIds(ids);
        // 查询 templateFree 数组
        List<DeliveryExpressTemplateFreeDO> freeList = expressTemplateFreeMapper.selectListByTemplateIds(ids);

        // 组合运费模板配置 RespBO
        return INSTANCE.convertMap(areaId, templateList, chargeList, freeList);
    }

}
