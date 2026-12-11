package cn.iocoder.yudao.module.trade.controller.merchant.logistics;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.trade.service.logistics.MerchantShippingCardService;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import cn.iocoder.yudao.module.trade.framework.merchant.MerchantSecurityService;
@RestController
@RequiredArgsConstructor
@RequestMapping("/trade/merchant/logistics/shipping-card")
@PreAuthorize("isAuthenticated()")
public class MerchantShippingCardController {
    private final MerchantShippingCardService cards;
    private final MerchantSecurityService security;

    @GetMapping("/list")
    public CommonResult<List<ShippingCardRespVO>> list() {
        return success(cards.list(security.requireOperatingMerchantId()));
    }

    @PutMapping("/confirm")
    public CommonResult<ShippingCardRespVO> confirm(@RequestParam Long id) {
        return success(cards.confirm(security.requireOperatingMerchantId(), id));
    }

    @PutMapping("/update")
    @ApiAccessLog(requestEnable = false)
    public CommonResult<ShippingCardRespVO> update(@RequestParam Long id, @Valid @RequestBody ShippingCardUpdateReqVO request) {
        return success(cards.update(security.requireOperatingMerchantId(), id, request));
    }

    @PostMapping("/create")
    @ApiAccessLog(requestEnable = false)
    public CommonResult<ShippingCardRespVO> create(@Valid @RequestBody ShippingCardCreateReqVO request) {
        return success(cards.create(security.requireOperatingMerchantId(), request));
    }
}
