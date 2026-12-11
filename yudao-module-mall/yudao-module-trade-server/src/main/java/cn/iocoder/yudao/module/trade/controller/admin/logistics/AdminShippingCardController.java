package cn.iocoder.yudao.module.trade.controller.admin.logistics;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.trade.service.logistics.MerchantShippingCardService;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardRespVO;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequiredArgsConstructor
@RequestMapping("/trade/logistics/shipping-card")
@PreAuthorize("@ss.hasAnyPermissions('trade:delivery:express-template:create','trade:delivery:express-template:update','trade:delivery:express-template:query')")
public class AdminShippingCardController {
    private final MerchantShippingCardService cards;

    @GetMapping("/list")
    public CommonResult<List<ShippingCardRespVO>> list(@RequestParam Long merchantId) {
        return success(cards.list(merchantId));
    }

    @PreAuthorize("@ss.hasAnyPermissions('trade:delivery:express-template:create','trade:delivery:express-template:update')")
    @PutMapping("/confirm")
    public CommonResult<ShippingCardRespVO> confirm(@RequestParam Long merchantId, @RequestParam Long id) {
        return success(cards.confirm(merchantId, id));
    }
}
