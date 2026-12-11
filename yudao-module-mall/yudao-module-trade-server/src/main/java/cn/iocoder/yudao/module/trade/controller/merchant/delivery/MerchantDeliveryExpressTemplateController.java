package cn.iocoder.yudao.module.trade.controller.merchant.delivery;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.ip.core.Area;
import cn.iocoder.yudao.framework.ip.core.utils.AreaUtils;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.expresstemplate.*;
import cn.iocoder.yudao.module.trade.convert.delivery.DeliveryExpressTemplateConvert;
import cn.iocoder.yudao.module.trade.framework.merchant.MerchantSecurityService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressTemplateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.EXPRESS_TEMPLATE_NOT_EXISTS;

@RestController
@RequestMapping("/trade/merchant/delivery/express-template")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class MerchantDeliveryExpressTemplateController {
    private final MerchantSecurityService security;
    private final DeliveryExpressTemplateService templates;

    @GetMapping("/page")
    public CommonResult<PageResult<DeliveryExpressTemplateRespVO>> page(@Valid DeliveryExpressTemplatePageReqVO request) {
        request.setMerchantId(security.requireOperatingMerchantId());
        return success(templates.getDeliveryExpressTemplatePage(request));
    }

    @GetMapping("/list-all-simple")
    public CommonResult<List<DeliveryExpressTemplateSimpleRespVO>> list() {
        return success(DeliveryExpressTemplateConvert.INSTANCE.convertList1(templates.listByMerchant(security.requireOperatingMerchantId())));
    }

    @GetMapping("/get")
    public CommonResult<DeliveryExpressTemplateDetailRespVO> get(@RequestParam Long id) {
        requireOwner(id, security.requireOperatingMerchantId());
        return success(templates.getDeliveryExpressTemplate(id));
    }

    @PostMapping("/create")
    public CommonResult<Long> create(@Valid @RequestBody DeliveryExpressTemplateCreateReqVO request) {
        requireMerchant(security.requireOperatingMerchantId(), request.getMerchantId());
        return success(templates.createDeliveryExpressTemplate(request));
    }

    @PutMapping("/update")
    public CommonResult<Boolean> update(@Valid @RequestBody DeliveryExpressTemplateUpdateReqVO request) {
        Long merchantId = security.requireOperatingMerchantId();
        requireMerchant(merchantId, request.getMerchantId());
        requireOwner(request.getId(), merchantId);
        templates.updateDeliveryExpressTemplate(request);
        return success(true);
    }

    @DeleteMapping("/delete")
    public CommonResult<Boolean> delete(@RequestParam Long id) {
        requireOwner(id, security.requireOperatingMerchantId());
        templates.deleteDeliveryExpressTemplate(id);
        return success(true);
    }

    private void requireOwner(Long id, Long merchantId) {
        requireMerchant(merchantId, templates.validateDeliveryExpressTemplate(id).getMerchantId());
    }

    private static void requireMerchant(Long current, Long requested) {
        if (!current.equals(requested)) {
            throw exception(EXPRESS_TEMPLATE_NOT_EXISTS);
        }
    }

    @GetMapping("/area-tree")
    public CommonResult<List<AreaNode>> areaTree() {
        security.requireOperatingMerchantId();
        return success(AreaNode.childrenOf(AreaUtils.getArea(Area.ID_CHINA)));
    }

    public record AreaNode(Integer id, String name, List<AreaNode> children) {
        static List<AreaNode> childrenOf(Area area) {
            return area.getChildren() == null ? List.of() : area.getChildren().stream()
                    .map(child -> new AreaNode(child.getId(), child.getName(), childrenOf(child))).toList();
        }
    }
}
