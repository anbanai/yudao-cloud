package cn.iocoder.yudao.module.product.api.merchant;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantMapper;
import cn.iocoder.yudao.module.product.service.merchant.ProductMerchantService;
import jakarta.annotation.Resource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@Validated
public class ProductMerchantApiImpl implements ProductMerchantApi {

    @Resource
    private ProductMerchantService merchantService;

    @Resource
    private ProductMerchantMapper merchantMapper;

    @Override
    public CommonResult<Map<Long, String>> getAvailableNames(List<Long> ids) {
        var names = new LinkedHashMap<Long, String>();
        for (var merchant : merchantMapper.selectAvailableNames(ids)) {
            names.put(merchant.getId(), StrUtil.blankToDefault(merchant.getStoreName(), merchant.getName()));
        }
        return success(names);
    }

    @Override
    public CommonResult<Boolean> validateMerchantAvailable(Long id) {
        merchantService.validateMerchantAvailable(id);
        return success(true);
    }

}
