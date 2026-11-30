package cn.iocoder.yudao.module.product.service.merchant;

import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.framework.file.core.utils.FileUploadPolicy;
import cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantApplicationTermsRespVO;
import cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantApplicationTermsSaveReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantApplicationTermsDO;
import cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantApplicationTermsMapper;
import cn.iocoder.yudao.module.product.framework.merchant.config.ProductMerchantApplicationProperties;
import jakarta.annotation.Resource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Objects;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_TERMS_DOCUMENT_INVALID;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_TERMS_PUBLISH_CONFLICT;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_TERMS_URL_INVALID;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_TERMS_VERSION_REUSED;

@Service
public class ProductMerchantApplicationTermsService {

    private static final long MAX_PDF_BYTES = 10 * 1024 * 1024;
    private static final String PDF_MIME_TYPE = "application/pdf";

    @Resource
    private ProductMerchantApplicationProperties properties;
    @Resource
    private ProductMerchantApplicationTermsMapper termsMapper;
    @Resource
    private FileApi fileApi;

    public ProductMerchantApplicationTermsRespVO getCurrent() {
        return toResponse(termsMapper.selectLatest(getTenantId()));
    }

    public ProductMerchantApplicationTermsRespVO getCurrentForSubmission() {
        return toResponse(termsMapper.selectLatestForUpdate(getTenantId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public ProductMerchantApplicationTermsRespVO publish(ProductMerchantApplicationTermsSaveReqVO reqVO) {
        ProductMerchantApplicationTermsDO publication = BeanUtils.toBean(reqVO, ProductMerchantApplicationTermsDO.class);
        publication.setAgreementVersion(reqVO.getAgreementVersion().trim());
        publication.setAgreementUrl(reqVO.getAgreementUrl().trim());
        publication.setPrivacyPolicyVersion(reqVO.getPrivacyPolicyVersion().trim());
        publication.setPrivacyPolicyUrl(reqVO.getPrivacyPolicyUrl().trim());
        if (!isStableUrl(publication.getAgreementUrl()) || !isStableUrl(publication.getPrivacyPolicyUrl())) {
            throw exception(MERCHANT_TERMS_URL_INVALID);
        }

        Long tenantId = getTenantId();
        ProductMerchantApplicationTermsDO latest = termsMapper.selectLatest(tenantId);
        ProductMerchantApplicationTermsRespVO current = toResponse(latest);
        if (!Objects.equals(reqVO.getExpectedRevision(), current.getRevision())) {
            throw exception(MERCHANT_TERMS_PUBLISH_CONFLICT);
        }
        if (latest == null && Boolean.TRUE.equals(current.getAvailable())) {
            validateVersions(publication, current);
        }
        for (ProductMerchantApplicationTermsDO previous : termsMapper.selectByVersions(
                tenantId, publication.getAgreementVersion(), publication.getPrivacyPolicyVersion())) {
            validateVersions(publication, toResponse(previous));
        }
        publication.setRevision(current.getRevision());
        if (latest != null && Objects.equals(current, toResponse(publication))) {
            return current;
        }
        publication.setTenantId(tenantId);
        publication.setRevision(current.getRevision() + 1);
        try {
            if (latest == null && Boolean.TRUE.equals(current.getAvailable())) {
                // Existing submissions store the versions from the legacy configuration.
                ProductMerchantApplicationTermsDO legacy = BeanUtils.toBean(current,
                        ProductMerchantApplicationTermsDO.class);
                legacy.setTenantId(tenantId);
                termsMapper.insert(legacy);
            }
            termsMapper.insert(publication);
        } catch (DuplicateKeyException ignored) {
            throw exception(MERCHANT_TERMS_PUBLISH_CONFLICT);
        }
        return toResponse(publication);
    }

    public String uploadPdf(MultipartFile file) throws IOException {
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".pdf")
                || file.isEmpty() || file.getSize() > MAX_PDF_BYTES) {
            throw exception(MERCHANT_TERMS_DOCUMENT_INVALID);
        }
        byte[] content = file.getBytes();
        FileUploadPolicy.validateQualificationDocument(name, content, PDF_MIME_TYPE);
        String url = fileApi.createFile(content, name, "merchant-terms", PDF_MIME_TYPE);
        if (!isStableUrl(url)) {
            throw exception(MERCHANT_TERMS_URL_INVALID);
        }
        return url;
    }

    private void validateVersions(ProductMerchantApplicationTermsDO next, ProductMerchantApplicationTermsRespVO previous) {
        if ((next.getAgreementVersion().equalsIgnoreCase(previous.getAgreementVersion())
                && !next.getAgreementUrl().equals(previous.getAgreementUrl()))
                || (next.getPrivacyPolicyVersion().equalsIgnoreCase(previous.getPrivacyPolicyVersion())
                && !next.getPrivacyPolicyUrl().equals(previous.getPrivacyPolicyUrl()))) {
            throw exception(MERCHANT_TERMS_VERSION_REUSED);
        }
    }

    private ProductMerchantApplicationTermsRespVO toResponse(ProductMerchantApplicationTermsDO publication) {
        if (publication != null) {
            return BeanUtils.toBean(publication, ProductMerchantApplicationTermsRespVO.class).setAvailable(true);
        }
        return new ProductMerchantApplicationTermsRespVO()
                .setAvailable(properties.isConfigured())
                .setRevision(0)
                .setAgreementVersion(properties.getAgreementVersion())
                .setAgreementUrl(properties.getAgreementUrl())
                .setPrivacyPolicyVersion(properties.getPrivacyPolicyVersion())
                .setPrivacyPolicyUrl(properties.getPrivacyPolicyUrl());
    }

    private static boolean isStableUrl(String value) {
        return ProductMerchantApplicationProperties.isReadableUrl(value) && !value.contains("?");
    }

    private static Long getTenantId() {
        return Objects.requireNonNullElse(TenantContextHolder.getTenantId(), 0L);
    }
}
