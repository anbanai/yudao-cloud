package cn.iocoder.yudao.module.product.controller.admin.merchant;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantApplicationTermsRespVO;
import cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantApplicationTermsSaveReqVO;
import cn.iocoder.yudao.module.product.service.merchant.ProductMerchantApplicationTermsService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 商家入驻协议")
@RestController
@RequestMapping("/product/merchant/application-terms")
@Validated
@PreAuthorize("@ss.hasPermission('product:merchant:update')")
public class ProductMerchantApplicationTermsController {

    @Resource
    private ProductMerchantApplicationTermsService termsService;

    @GetMapping("/get")
    public CommonResult<ProductMerchantApplicationTermsRespVO> getCurrent() {
        return success(termsService.getCurrent());
    }

    @PutMapping("/publish")
    public CommonResult<ProductMerchantApplicationTermsRespVO> publish(
            @Valid @RequestBody ProductMerchantApplicationTermsSaveReqVO reqVO) {
        return success(termsService.publish(reqVO));
    }

    @PostMapping("/upload")
    public CommonResult<String> upload(@RequestParam("file") MultipartFile file) throws IOException {
        return success(termsService.uploadPdf(file));
    }
}
