package cn.iocoder.yudao.module.product.controller.merchant;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.enums.FileUploadSceneEnum;
import cn.iocoder.yudao.module.product.controller.merchant.vo.ProductMerchantStoreProfileReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantDO;
import cn.iocoder.yudao.module.product.framework.merchant.MerchantSecurityService;
import cn.iocoder.yudao.module.product.service.merchant.ProductMerchantService;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ProductMerchantProfileControllerTest extends BaseMockitoUnitTest {

    @InjectMocks private ProductMerchantProfileController controller;
    @Mock private MerchantSecurityService security;
    @Mock private ProductMerchantService merchants;
    @Mock private FileApi files;

    private final ProductMerchantDO merchant = new ProductMerchantDO().setId(7L).setLogoUrl("/old.png");

    @Test
    void uploadLogo_usesBoundMerchantAndProductImagePolicy() throws Exception {
        assertThat(ProductMerchantProfileController.class.getMethod("uploadLogo", MultipartFile.class)
                .getAnnotation(PreAuthorize.class).value()).isEqualTo("isAuthenticated()");
        when(security.requireBoundMerchant()).thenReturn(merchant);
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        when(files.createFile(png, "tea.png", "merchant-logos/7", "image/png", FileUploadSceneEnum.PRODUCT))
                .thenReturn("/tea.png");
        var file = new MockMultipartFile("file", "tea.png", "image/png", png);

        assertThat(controller.uploadLogo(file).getCheckedData()).isEqualTo("/tea.png");
        verifyNoInteractions(merchants);
    }

    @Test
    void uploadLogo_rejectsInvalidBindingAndNonImageContentBeforeStorage() {
        var file = new MockMultipartFile("file", "tea.png", "image/png", new byte[]{1});
        when(security.requireBoundMerchant()).thenThrow(new AccessDeniedException("未绑定")).thenReturn(merchant);
        assertThatThrownBy(() -> controller.uploadLogo(file)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.uploadLogo(file)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> controller.uploadLogo(new MockMultipartFile("file", new byte[0])))
                .isInstanceOf(ServiceException.class);
        var oversized = new MockMultipartFile("file", "tea.png", "image/png", new byte[]{1}) {
            @Override
            public long getSize() {
                return FileUploadSceneEnum.PRODUCT.getMaxBytes() + 1;
            }
        };
        assertThatThrownBy(() -> controller.uploadLogo(oversized))
                .isInstanceOf(ServiceException.class).hasMessageContaining("20MB");
        verifyNoInteractions(files);
    }

    @Test
    void updateProfile_validatesChangedLogoAndAllowsEditingLegacyDescription() {
        when(security.requireBoundMerchant()).thenReturn(merchant);
        var request = new ProductMerchantStoreProfileReqVO().setStoreName("茶庄").setDescription("春茶")
                .setLogoUrl("/old.png");
        controller.updateProfile(request);
        verify(merchants).updateStoreProfile(7L, "茶庄", "/old.png", "春茶");
        verifyNoInteractions(files);

        request.setLogoUrl("/new.png");
        when(files.validateImageUrl("/new.png", "product"))
                .thenReturn(CommonResult.success(false)).thenReturn(CommonResult.success(true));
        assertThatThrownBy(() -> controller.updateProfile(request)).isInstanceOf(ServiceException.class);
        controller.updateProfile(request);
        verify(merchants).updateStoreProfile(7L, "茶庄", "/new.png", "春茶");
    }
}
