package cn.iocoder.yudao.module.trade.controller.merchant.logistics;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsPrintDeviceRespVO;
import cn.iocoder.yudao.module.trade.framework.merchant.MerchantSecurityService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsManagementService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequiredArgsConstructor
@RequestMapping("/trade/merchant/logistics/sf")
@PreAuthorize("isAuthenticated()")
public class MerchantSfPrintDeviceController {

    private final MerchantSecurityService merchantSecurityService;
    private final LogisticsManagementService managementService;

    @GetMapping("/devices")
    public CommonResult<List<LogisticsPrintDeviceRespVO>> getDevices() {
        return success(managementService.getMerchantDevices(merchantSecurityService.requireOperatingMerchantId()));
    }
}
