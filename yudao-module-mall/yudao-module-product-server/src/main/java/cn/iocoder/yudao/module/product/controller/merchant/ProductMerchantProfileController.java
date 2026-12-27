package cn.iocoder.yudao.module.product.controller.merchant;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.enums.FileUploadSceneEnum;
import cn.iocoder.yudao.module.infra.framework.file.core.utils.FileUploadPolicy;
import cn.iocoder.yudao.module.product.controller.merchant.vo.ProductMerchantStoreProfileReqVO;
import cn.iocoder.yudao.module.product.controller.merchant.vo.ProductMerchantStoreProfileRespVO;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantDO;
import cn.iocoder.yudao.module.product.framework.merchant.MerchantSecurityService;
import cn.iocoder.yudao.module.product.service.merchant.ProductMerchantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.infra.enums.ErrorCodeConstants.FILE_IS_EMPTY;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_IMAGE_INVALID;

@Tag(name = "商家端 - 店铺资料")
@RestController
@RequestMapping("/product/merchant/profile")
@PreAuthorize("denyAll()")
@Validated
public class ProductMerchantProfileController {

    @Resource
    private ProductMerchantService merchantService;
    @Resource
    private MerchantSecurityService merchantSecurityService;
    @Resource
    private FileApi fileApi;

    @GetMapping("/get")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "获取店铺展示资料")
    public CommonResult<ProductMerchantStoreProfileRespVO> getProfile() {
        ProductMerchantDO merchant = merchantSecurityService.requireBoundMerchant();
        ProductMerchantStoreProfileRespVO resp = BeanUtils.toBean(merchant, ProductMerchantStoreProfileRespVO.class);
        resp.setMerchantId(merchant.getId());
        return success(resp);
    }

    @PostMapping("/logo-upload")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "上传店铺 Logo")
    public CommonResult<String> uploadLogo(@RequestParam("file") MultipartFile file) throws IOException {
        ProductMerchantDO merchant = merchantSecurityService.requireBoundMerchant();
        if (file.isEmpty()) {
            throw exception(FILE_IS_EMPTY);
        }
        String name = file.getOriginalFilename();
        String type = file.getContentType();
        FileUploadPolicy.validateMetadata(FileUploadSceneEnum.PRODUCT, name, type, file.getSize());
        byte[] content = file.getBytes();
        FileUploadPolicy.validateImage(FileUploadSceneEnum.PRODUCT, name, content, type);
        return success(fileApi.createFile(content, name, "merchant-logos/" + merchant.getId(), type,
                FileUploadSceneEnum.PRODUCT));
    }

    @PutMapping("/update")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "更新店铺展示资料")
    public CommonResult<Boolean> updateProfile(@Valid @RequestBody ProductMerchantStoreProfileReqVO reqVO) {
        ProductMerchantDO merchant = merchantSecurityService.requireBoundMerchant();
        String logoUrl = reqVO.getLogoUrl();
        if (logoUrl != null && !logoUrl.isBlank() && !logoUrl.equals(merchant.getLogoUrl())
                && !Boolean.TRUE.equals(fileApi.validateImageUrl(logoUrl, FileUploadSceneEnum.PRODUCT.getValue())
                        .getCheckedData())) {
            throw exception(SPU_IMAGE_INVALID);
        }
        merchantService.updateStoreProfile(merchant.getId(), reqVO.getStoreName(), logoUrl, reqVO.getDescription());
        return success(true);
    }
}
