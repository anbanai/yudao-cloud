package cn.iocoder.yudao.module.product.service.merchant;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantApplicationDraftReqVO;
import cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantApplicationSubmitReqVO;
import cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantApplicationTermsRespVO;
import cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantApplicationTermsSaveReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantApplicationDO;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantApplicationQualificationDO;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantBusinessTypeDO;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantDO;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantQualificationRequirementDO;
import cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantApplicationMapper;
import cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantApplicationQualificationMapper;
import cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantBusinessTypeMapper;
import cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantMapper;
import cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantQualificationRequirementMapper;
import cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantReviewRecordMapper;
import cn.iocoder.yudao.module.product.enums.merchant.ProductMerchantApplicationStatusEnum;
import cn.iocoder.yudao.module.product.enums.merchant.ProductMerchantStatusEnum;
import cn.iocoder.yudao.module.product.framework.merchant.config.ProductMerchantApplicationConfig;
import cn.iocoder.yudao.module.product.framework.merchant.config.ProductMerchantApplicationProperties;
import cn.iocoder.yudao.module.system.api.merchant.SystemMerchantUserApi;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.cloud.autoconfigure.RefreshAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.time.LocalDate;

import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_APPLICATION_CREDIT_CODE_EXISTS;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_APPLICATION_CREDIT_CODE_INVALID;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_APPLICATION_MOBILE_INVALID;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_APPLICATION_QUALIFICATION_REQUIRED;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_APPLICATION_REJECT_REASON_REQUIRED;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_APPLICATION_STATUS_ERROR;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_APPLICATION_TERMS_INVALID;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.MERCHANT_TERMS_VERSION_REUSED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Import({ProductMerchantApplicationServiceImpl.class, ProductMerchantServiceImpl.class,
        ProductMerchantApplicationConfig.class, ProductMerchantBusinessTypeServiceImpl.class,
        ProductMerchantApplicationTermsService.class, RefreshAutoConfiguration.class})
@TestPropertySource(properties = {
        "yudao.product.merchant.application.agreement-version=merchant-agreement-2026-10",
        "yudao.product.merchant.application.agreement-url=/merchant-agreement/merchant-agreement-2026-10.pdf",
        "yudao.product.merchant.application.privacy-policy-version=privacy-policy-2026-10",
        "yudao.product.merchant.application.privacy-policy-url=/merchant-agreement/privacy-policy-2026-10.pdf"
})
class ProductMerchantApplicationServiceImplTest extends BaseDbUnitTest {

    @Resource
    private ProductMerchantApplicationService applicationService;
    @Resource
    private ProductMerchantApplicationTermsService termsService;
    @Resource
    private ProductMerchantMapper merchantMapper;
    @Resource
    private ProductMerchantApplicationMapper applicationMapper;
    @Resource
    private ProductMerchantApplicationQualificationMapper applicationQualificationMapper;
    @Resource
    private ProductMerchantBusinessTypeMapper businessTypeMapper;
    @Resource
    private ProductMerchantQualificationRequirementMapper requirementMapper;
    @Resource
    private ProductMerchantReviewRecordMapper reviewRecordMapper;
    @Resource
    private ProductMerchantService merchantService;
    @Resource
    private ProductMerchantApplicationProperties applicationProperties;
    @Resource
    private ProductMerchantBusinessTypeService businessTypeService;
    @Resource
    private javax.sql.DataSource dataSource;
    @MockBean
    private SystemMerchantUserApi systemMerchantUserApi;

    @MockBean
    private FileApi fileApi;

    @BeforeEach
    void setUpMerchantBinding() {
        when(systemMerchantUserApi.validateMerchantBinding(any(), any())).thenReturn(CommonResult.success(true));
        when(fileApi.isMerchantQualificationFileOwnedBy(any(), any())).thenReturn(CommonResult.success(true));
    }

    @Test
    void saveDraft_doesNotBindAccountWhenDraftValidationFails() {
        ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
        when(systemMerchantUserApi.bindMerchantId(any(), any())).thenReturn(CommonResult.success(true));
        ProductMerchantApplicationDraftReqVO invalidDraft = new ProductMerchantApplicationDraftReqVO()
                .setBusinessTypes(List.of(businessType.getCode()))
                .setName("新商家")
                .setStoreName("新店铺")
                .setCompanyName("新企业")
                .setCreditCode("91350100M000100Y43")
                .setLegalPerson("张三")
                .setContactName("李四")
                .setContactMobile("13800138000")
                .setQualifications(List.of(new cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantApplicationQualificationReqVO()
                        .setCode("UNKNOWN")));

        assertThatThrownBy(() -> applicationService.saveDraft(2001L, invalidDraft)).isInstanceOf(RuntimeException.class);
        verifyNoInteractions(systemMerchantUserApi);
        assertThat(merchantMapper.selectByOwnerAccountId(2001L)).isNull();
    }

    @Test
    void saveDraft_bindsCommittedMerchantAndIsIdempotent() {
        ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
        when(systemMerchantUserApi.bindMerchantId(any(), any())).thenReturn(CommonResult.success(true));
        ProductMerchantApplicationDraftReqVO draft = new ProductMerchantApplicationDraftReqVO()
                .setBusinessTypes(List.of(businessType.getCode()))
                .setName("新商家").setStoreName("新店铺").setCompanyName("新企业")
                .setCreditCode("91350100M000100Y43").setLegalPerson("张三")
                .setContactName("李四").setContactMobile("13800138000");

        Long applicationId = applicationService.saveDraft(2002L, draft);
        ProductMerchantDO merchant = merchantMapper.selectByOwnerAccountId(2002L);

        assertThat(applicationId).isNotNull();
        assertThat(merchant).isNotNull();
        verify(systemMerchantUserApi).bindMerchantId(2002L, merchant.getId());

        applicationService.saveDraft(2002L, draft);

        verify(systemMerchantUserApi, org.mockito.Mockito.times(2))
                .bindMerchantId(2002L, merchant.getId());
    }

    @Test
    void saveDraft_retriesSameCommittedMerchantWhenBindingRpcFails() {
        ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
        when(systemMerchantUserApi.bindMerchantId(any(), any()))
                .thenThrow(new IllegalStateException("temporary RPC failure"));
        ProductMerchantApplicationDraftReqVO draft = new ProductMerchantApplicationDraftReqVO()
                .setBusinessTypes(List.of(businessType.getCode())).setName("可重试商家")
                .setStoreName("可重试店铺").setCompanyName("可重试企业")
                .setCreditCode("91350100M000100Y43").setLegalPerson("张三")
                .setContactName("李四").setContactMobile("13800138000");

        assertThatThrownBy(() -> applicationService.saveDraft(2003L, draft))
                .extracting("code").isEqualTo(cn.iocoder.yudao.module.product.enums.ErrorCodeConstants
                        .MERCHANT_IDENTITY_BIND_FAILED.getCode());
        ProductMerchantDO merchant = merchantMapper.selectByOwnerAccountId(2003L);
        assertThat(merchant).isNotNull();
        doReturn(CommonResult.success(true)).when(systemMerchantUserApi).bindMerchantId(any(), any());
        applicationService.saveDraft(2003L, draft);
        assertThat(merchantMapper.selectByOwnerAccountId(2003L).getId()).isEqualTo(merchant.getId());
        verify(systemMerchantUserApi, org.mockito.Mockito.times(2)).bindMerchantId(2003L, merchant.getId());
    }

    @Test
    void submit_requiresEnabledRequiredQualificationAndLeavesDraftUnchanged() {
        ProductMerchantDO merchant = createMerchant(1001L, ProductMerchantStatusEnum.DRAFT.getStatus());
        ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
        createBusinessType("WHOLESALE");
        ProductMerchantApplicationDO application = createApplication(merchant, businessType.getCode(),
                "初始申请", "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        application.setBusinessTypes(List.of("RETAIL", "WHOLESALE"));
        applicationMapper.updateById(application);
        requirementMapper.insert(new ProductMerchantQualificationRequirementDO().setBusinessType("RETAIL")
                .setCode("BUSINESS_LICENSE").setName("营业执照").setRequired(false).setEnabled(true).setSort(1));
        requirementMapper.insert(new ProductMerchantQualificationRequirementDO().setBusinessType("WHOLESALE")
                .setCode("WHOLESALE_LICENSE").setName("批发许可").setRequired(true).setEnabled(true).setSort(1));

        assertThatThrownBy(() -> applicationService.submit(1001L, acceptedConsent(), "198.51.100.11"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_QUALIFICATION_REQUIRED.getCode());

        assertThat(applicationMapper.selectById(application.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.DRAFT.getStatus());
    }

    @Test
    void submit_snapshotsConsentVersionsAndServerDerivedRequestIp() {
        ProductMerchantDO merchant = createMerchant(1004L, ProductMerchantStatusEnum.DRAFT.getStatus());
        ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
        ProductMerchantApplicationDO application = createApplication(merchant, businessType.getCode(),
                "同意留档申请", "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());

        applicationService.submit(1004L, acceptedConsent(), "198.51.100.23");

        ProductMerchantApplicationDO submitted = applicationMapper.selectById(application.getId());
        assertThat(submitted.getConsentAccepted()).isTrue();
        assertThat(submitted.getAgreementVersion()).isEqualTo("merchant-agreement-2026-10");
        assertThat(submitted.getPrivacyPolicyVersion()).isEqualTo("privacy-policy-2026-10");
        assertThat(submitted.getConsentTime()).isNotNull();
        assertThat(submitted.getConsentIp()).isEqualTo("198.51.100.23");
        assertThat(reviewRecordMapper.selectListByMerchantId(merchant.getId())).singleElement().satisfies(record -> {
            assertThat(record.getAction()).isEqualTo("SUBMIT");
            assertThat(record.getOperatorId()).isEqualTo(1004L);
            assertThat(record.getOperatorType()).isEqualTo(3);
            assertThat(record.getStatusFrom()).isEqualTo(ProductMerchantStatusEnum.DRAFT.getStatus());
            assertThat(record.getStatusTo()).isEqualTo(ProductMerchantStatusEnum.PENDING.getStatus());
            assertThat(record.getReviewerId()).isNull();
        });
    }

    @Test
    void termsUploadAcceptsPdfAndRejectsRenamedContent() throws Exception {
        byte[] pdf = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
        when(fileApi.createFile(pdf, "terms.pdf", "merchant-terms", "application/pdf"))
                .thenReturn("https://files.example.com/terms.pdf");

        assertThat(termsService.uploadPdf(new MockMultipartFile("file", "terms.pdf", "application/pdf", pdf)))
                .isEqualTo("https://files.example.com/terms.pdf");
        assertThatThrownBy(() -> termsService.uploadPdf(new MockMultipartFile(
                "file", "terms.pdf", "application/pdf", new byte[] {1, 2, 3})))
                .isInstanceOf(cn.iocoder.yudao.framework.common.exception.ServiceException.class);
    }

    @Test
    void publishFirstTerms_completesPartialLegacyConfiguration() {
        String agreementUrl = applicationProperties.getAgreementUrl();
        applicationProperties.setAgreementUrl(null);
        try {
            assertThat(termsService.getCurrent().getAvailable()).isFalse();
            ProductMerchantApplicationTermsRespVO published = termsService.publish(new ProductMerchantApplicationTermsSaveReqVO()
                    .setExpectedRevision(0).setAgreementVersion(applicationProperties.getAgreementVersion())
                    .setAgreementUrl(agreementUrl).setPrivacyPolicyVersion(applicationProperties.getPrivacyPolicyVersion())
                    .setPrivacyPolicyUrl(applicationProperties.getPrivacyPolicyUrl()));
            assertThat(published.getAvailable()).isTrue();
            assertThat(published.getRevision()).isEqualTo(1);
        } finally {
            applicationProperties.setAgreementUrl(agreementUrl);
        }
    }

    @Test
    void publishedTermsSupportTenantScopedSubmissionRejectionAndApproval() {
        Long previousTenant = TenantContextHolder.getTenantId();
        TenantContextHolder.setTenantId(7L);
        try {
            termsService.publish(new ProductMerchantApplicationTermsSaveReqVO().setExpectedRevision(0)
                    .setAgreementVersion("agreement-v2").setAgreementUrl("https://files.example.com/agreement-v2.pdf")
                    .setPrivacyPolicyVersion("privacy-v2").setPrivacyPolicyUrl("https://files.example.com/privacy-v2.pdf"));
            assertThat(termsService.getCurrent().getAgreementVersion()).isEqualTo("agreement-v2");
            assertThatThrownBy(() -> termsService.publish(new ProductMerchantApplicationTermsSaveReqVO()
                    .setExpectedRevision(1).setAgreementVersion("merchant-agreement-2026-10")
                    .setAgreementUrl("https://files.example.com/legacy-replacement.pdf")
                    .setPrivacyPolicyVersion("privacy-v2").setPrivacyPolicyUrl("https://files.example.com/privacy-v2.pdf")))
                    .extracting("code").isEqualTo(MERCHANT_TERMS_VERSION_REUSED.getCode());
            assertThatThrownBy(() -> termsService.publish(new ProductMerchantApplicationTermsSaveReqVO().setExpectedRevision(0)
                    .setAgreementVersion("stale-v3").setAgreementUrl("https://files.example.com/agreement-v3.pdf")
                    .setPrivacyPolicyVersion("privacy-v2").setPrivacyPolicyUrl("https://files.example.com/privacy-v2.pdf")))
                    .extracting("code").isEqualTo(cn.iocoder.yudao.module.product.enums.ErrorCodeConstants
                            .MERCHANT_TERMS_PUBLISH_CONFLICT.getCode());
            TenantContextHolder.setTenantId(8L);
            assertThat(termsService.getCurrent().getAgreementVersion()).isEqualTo("merchant-agreement-2026-10");
            TenantContextHolder.setTenantId(7L);
            ProductMerchantDO merchant = createMerchant(1004L, ProductMerchantStatusEnum.DRAFT.getStatus());
            ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
            ProductMerchantApplicationDO application = createApplication(merchant, businessType.getCode(),
                    "新版协议申请", "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());

            assertThatThrownBy(() -> applicationService.submit(1004L, acceptedConsent(), "198.51.100.23"))
                    .extracting("code").isEqualTo(MERCHANT_APPLICATION_TERMS_INVALID.getCode());
            assertThatThrownBy(() -> applicationService.submit(1004L,
                    new ProductMerchantApplicationSubmitReqVO(), "198.51.100.23"))
                    .extracting("code").isEqualTo(MERCHANT_APPLICATION_TERMS_INVALID.getCode());
            applicationService.submit(1004L, acceptedConsent().setAgreementVersion("agreement-v2")
                    .setPrivacyPolicyVersion("privacy-v2"), "198.51.100.23");

            assertThat(applicationMapper.selectById(application.getId()).getAgreementVersion()).isEqualTo("agreement-v2");
            applicationService.reject(application.getId(), "请补正店铺名称", 9001L);
            when(systemMerchantUserApi.bindMerchantId(1004L, merchant.getId())).thenReturn(CommonResult.success(true));
            when(systemMerchantUserApi.bindApprovedMerchant(any(), any(), any())).thenReturn(CommonResult.success(true));
            Long correctedId = applicationService.saveDraft(1004L, new ProductMerchantApplicationDraftReqVO()
                    .setStoreName("补正后的店铺").setBusinessTypes(List.of("RETAIL")).setQualifications(List.of()));
            applicationService.submit(1004L, acceptedConsent().setAgreementVersion("agreement-v2")
                    .setPrivacyPolicyVersion("privacy-v2"), "198.51.100.24");
            applicationService.approve(correctedId, 9001L);

            assertThat(applicationMapper.selectById(correctedId).getVersionNo()).isEqualTo(2);
            assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                    .isEqualTo(ProductMerchantStatusEnum.APPROVED.getStatus());
            assertThat(reviewRecordMapper.selectListByMerchantId(merchant.getId()))
                    .extracting("action").containsExactlyInAnyOrder("SUBMIT", "REJECT", "SUBMIT", "APPROVE");

            assertThatThrownBy(() -> termsService.publish(new ProductMerchantApplicationTermsSaveReqVO().setExpectedRevision(1)
                    .setAgreementVersion("agreement-v2").setAgreementUrl("https://files.example.com/replacement.pdf")
                    .setPrivacyPolicyVersion("privacy-v2").setPrivacyPolicyUrl("https://files.example.com/privacy-v2.pdf")))
                    .isInstanceOf(cn.iocoder.yudao.framework.common.exception.ServiceException.class);
        } finally {
            TenantContextHolder.setTenantId(previousTenant);
        }
    }

    @Test
    void submit_rejectsConsentThatWasNotAccepted() {
        ProductMerchantDO merchant = createMerchant(1005L, ProductMerchantStatusEnum.DRAFT.getStatus());
        ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
        ProductMerchantApplicationDO application = createApplication(merchant, businessType.getCode(),
                "未同意申请", "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        ProductMerchantApplicationSubmitReqVO consent = acceptedConsent().setAccepted(false);

        assertThatThrownBy(() -> applicationService.submit(1005L, consent, "198.51.100.24"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_TERMS_INVALID.getCode());
        assertThat(applicationMapper.selectById(application.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
    }

    @Test
    void submit_rejectsConsentVersionsThatAreNotCurrent() {
        ProductMerchantDO merchant = createMerchant(1009L, ProductMerchantStatusEnum.DRAFT.getStatus());
        ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
        ProductMerchantApplicationDO application = createApplication(merchant, businessType.getCode(),
                "使用旧协议的申请", "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        ProductMerchantApplicationSubmitReqVO staleConsent = acceptedConsent()
                .setAgreementVersion("merchant-agreement-old");

        assertThatThrownBy(() -> applicationService.submit(1009L, staleConsent, "198.51.100.26"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_TERMS_INVALID.getCode());
        assertThat(applicationMapper.selectById(application.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.DRAFT.getStatus());
    }

    @Test
    void submit_rejectsQualificationThatIsNotYetEffective() {
        ProductMerchantDO merchant = createMerchant(1008L, ProductMerchantStatusEnum.DRAFT.getStatus());
        ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
        ProductMerchantApplicationDO application = createApplication(merchant, businessType.getCode(),
                "资质未生效申请", "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        requirementMapper.insert(new ProductMerchantQualificationRequirementDO().setBusinessType("RETAIL")
                .setCode("BUSINESS_LICENSE").setName("营业执照").setRequired(false)
                .setValidityRequired(true).setEnabled(true).setSort(1));
        applicationQualificationMapper.insert(new ProductMerchantApplicationQualificationDO()
                .setApplicationId(application.getId()).setCode("BUSINESS_LICENSE")
                .setValidStart(LocalDate.now().plusDays(1)).setValidEnd(LocalDate.now().plusDays(30)));

        assertThatThrownBy(() -> applicationService.submit(1008L, acceptedConsent(), "198.51.100.25"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_QUALIFICATION_REQUIRED.getCode());
        assertThat(applicationMapper.selectById(application.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
    }

    @Test
    void submitAndApprove_whenTermsAreUnavailable() {
        ProductMerchantDO merchant = createMerchant(1010L, ProductMerchantStatusEnum.DRAFT.getStatus());
        ProductMerchantBusinessTypeDO businessType = createBusinessType("RETAIL");
        ProductMerchantApplicationDO application = createApplication(merchant, businessType.getCode(),
                "无协议申请", "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());

        String agreementUrl = applicationProperties.getAgreementUrl();
        applicationProperties.setAgreementUrl(null);
        try {
            applicationService.submit(1010L, new ProductMerchantApplicationSubmitReqVO(), "198.51.100.27");
        } finally {
            applicationProperties.setAgreementUrl(agreementUrl);
        }
        ProductMerchantApplicationDO submitted = applicationMapper.selectById(application.getId());
        assertThat(submitted.getStatus()).isEqualTo(ProductMerchantApplicationStatusEnum.PENDING.getStatus());
        assertThat(submitted.getConsentAccepted()).isFalse();
        assertThat(submitted.getAgreementVersion()).isNull();
        assertThat(submitted.getPrivacyPolicyVersion()).isNull();
        assertThat(submitted.getConsentTime()).isNull();
        assertThat(submitted.getConsentIp()).isNull();

        when(systemMerchantUserApi.bindApprovedMerchant(any(), any(), any())).thenReturn(CommonResult.success(true));
        applicationService.approve(application.getId(), 9001L);
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.APPROVED.getStatus());
    }

    @Test
    void freezeAndUnfreeze_appendReviewAuditRecords() {
        ProductMerchantDO merchant = createMerchant(1006L, ProductMerchantStatusEnum.APPROVED.getStatus());

        merchantService.freezeMerchant(merchant.getId(), 9002L);
        merchantService.unfreezeMerchant(merchant.getId(), 9003L);

        assertThat(applicationService.getReviewRecords(merchant.getId())).extracting("action")
                .containsExactly("UNFREEZE", "FREEZE");
        assertThat(applicationService.getReviewRecords(merchant.getId())).extracting("reviewerId")
                .containsExactly(9003L, 9002L);
        assertThat(applicationService.getReviewRecords(merchant.getId())).extracting("statusFrom")
                .containsExactly(ProductMerchantStatusEnum.FROZEN.getStatus(), ProductMerchantStatusEnum.APPROVED.getStatus());
        assertThat(applicationService.getReviewRecords(merchant.getId())).extracting("statusTo")
                .containsExactly(ProductMerchantStatusEnum.APPROVED.getStatus(), ProductMerchantStatusEnum.FROZEN.getStatus());
    }

    @Test
    void updateStoreProfile_rejectsReservedSellerName() {
        ProductMerchantDO merchant = createMerchant(1007L, ProductMerchantStatusEnum.APPROVED.getStatus());
        assertThatThrownBy(() -> merchantService.updateStoreProfile(merchant.getId(), " 平台自营 ", null, null))
                .hasMessageContaining("实际经营商家");
        assertThat(merchantMapper.selectById(merchant.getId()).getStoreName()).isEqualTo("原店铺名称");
    }

    @Test
    void updateStoreProfile_onlyChangesDisplayFieldsForApprovedMerchant() {
        ProductMerchantDO merchant = createMerchant(1007L, ProductMerchantStatusEnum.APPROVED.getStatus());

        merchantService.updateStoreProfile(merchant.getId(), "新店铺名称", "https://example.com/logo.png", "店铺介绍");

        ProductMerchantDO updated = merchantMapper.selectById(merchant.getId());
        assertThat(updated.getStoreName()).isEqualTo("新店铺名称");
        assertThat(updated.getLogoUrl()).isEqualTo("https://example.com/logo.png");
        assertThat(updated.getDescription()).isEqualTo("店铺介绍");
        assertThat(updated.getName()).isEqualTo("原店铺名称");
    }

    @Test
    void approve_changeCopiesApplicationSnapshotAndPersistsReviewRecord() {
        ProductMerchantDO merchant = createMerchant(1002L, ProductMerchantStatusEnum.CHANGE_PENDING.getStatus());
        ProductMerchantApplicationDO application = createApplication(merchant, "RETAIL", "新店铺名称",
                "CHANGE", ProductMerchantApplicationStatusEnum.PENDING.getStatus());

        applicationService.approve(application.getId(), 9001L);

        assertThat(merchantMapper.selectById(merchant.getId()).getName()).isEqualTo("新店铺名称");
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.APPROVED.getStatus());
        assertThat(applicationMapper.selectById(application.getId()).getMerchantName()).isEqualTo("新店铺名称");
        assertThat(applicationMapper.selectById(application.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.APPROVED.getStatus());
        assertThat(applicationService.getReviewRecords(merchant.getId())).hasSize(1)
                .first().satisfies(record -> {
                    assertThat(record.getAction()).isEqualTo("APPROVE");
                    assertThat(record.getReviewerId()).isEqualTo(9001L);
                });
    }

    @Test
    void reject_requiresNonBlankReasonAtServiceBoundary() {
        ProductMerchantDO merchant = createMerchant(1012L, ProductMerchantStatusEnum.PENDING.getStatus());
        ProductMerchantApplicationDO application = createApplication(merchant, "RETAIL", "待审核商家",
                "INITIAL", ProductMerchantApplicationStatusEnum.PENDING.getStatus());

        assertThatThrownBy(() -> applicationService.reject(application.getId(), "  ", 9005L))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_REJECT_REASON_REQUIRED.getCode());
        assertThat(applicationMapper.selectById(application.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.PENDING.getStatus());
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.PENDING.getStatus());
    }

    @Test
    void repairOfRejectedApplicationCreatesANewImmutableVersion() {
        when(systemMerchantUserApi.bindMerchantId(any(), any())).thenReturn(CommonResult.success(true));
        ProductMerchantDO merchant = createMerchant(1003L, ProductMerchantStatusEnum.REJECTED.getStatus());
        ProductMerchantApplicationDO rejected = createApplication(merchant, "RETAIL", "原申请名称",
                "INITIAL", ProductMerchantApplicationStatusEnum.REJECTED.getStatus());
        rejected.setBusinessTypes(List.of("RETAIL")).setConsentAccepted(true)
                .setAgreementVersion("old-agreement").setPrivacyPolicyVersion("old-privacy")
                .setConsentIp("198.51.100.3");
        applicationMapper.updateById(rejected);
        createBusinessType("WHOLESALE");
        ProductMerchantApplicationDraftReqVO repair = new ProductMerchantApplicationDraftReqVO()
                .setBusinessTypes(List.of("RETAIL", "WHOLESALE")).setName("更正后的名称");

        Long repairId = applicationService.saveDraft(1003L, repair);

        ProductMerchantApplicationDO savedRejected = applicationMapper.selectById(rejected.getId());
        ProductMerchantApplicationDO savedRepair = applicationMapper.selectById(repairId);
        assertThat(savedRejected.getMerchantName()).isEqualTo("原申请名称");
        assertThat(savedRejected.getStatus()).isEqualTo(ProductMerchantApplicationStatusEnum.REJECTED.getStatus());
        assertThat(savedRepair.getVersionNo()).isEqualTo(2);
        assertThat(savedRepair.getType()).isEqualTo("NEW");
        assertThat(savedRepair.getStatus()).isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        assertThat(savedRepair.getMerchantName()).isEqualTo("更正后的名称");
        assertThat(savedRepair.getCreditCode()).isEqualTo("91350100M000100Y43");
        assertThat(savedRepair.getBusinessTypes()).containsExactly("RETAIL", "WHOLESALE");
        assertThat(savedRepair.getConsentAccepted()).isNull();
        assertThat(savedRepair.getAgreementVersion()).isNull();
        assertThat(savedRepair.getPrivacyPolicyVersion()).isNull();
        assertThat(savedRepair.getConsentIp()).isNull();
    }

    @Test
    void submit_enforcesAllNumberPatternsAndKeepsRuleSnapshot() {
        ProductMerchantDO merchant = createMerchant(2010L, ProductMerchantStatusEnum.DRAFT.getStatus());
        createBusinessType("RETAIL");
        createBusinessType("WHOLESALE");
        ProductMerchantApplicationDO application = createApplication(merchant, "RETAIL", "格式校验申请",
                "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        application.setBusinessTypes(List.of("RETAIL", "WHOLESALE"));
        applicationMapper.updateById(application);
        requirementMapper.insert(new ProductMerchantQualificationRequirementDO().setBusinessType("RETAIL")
                .setCode("LICENSE").setName("执照").setRequired(false).setEnabled(true)
                .setCertificateNoRequired(true).setCertificateNoPattern("[A-Z0-9]{18}"));
        requirementMapper.insert(new ProductMerchantQualificationRequirementDO().setBusinessType("WHOLESALE")
                .setCode("LICENSE").setName("执照").setRequired(true).setEnabled(true)
                .setCertificateNoPattern("91[A-Z0-9]{16}"));
        ProductMerchantApplicationQualificationDO qualification = new ProductMerchantApplicationQualificationDO()
                .setApplicationId(application.getId()).setCode("LICENSE").setFileId(55L)
                .setCertificateNo("00110000MA1FL8X123");
        applicationQualificationMapper.insert(qualification);
        assertThatThrownBy(() -> applicationService.submit(2010L, acceptedConsent(), "198.51.100.30"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_QUALIFICATION_REQUIRED.getCode());
        assertThat(applicationMapper.selectById(application.getId()).getStatus()).isZero();
        assertThat(applicationQualificationMapper.selectById(qualification.getId()).getCertificateNoPattern()).isNull();

        qualification.setCertificateNo("91350100M000100Y43");
        applicationQualificationMapper.updateById(qualification);
        applicationService.submit(2010L, acceptedConsent(), "198.51.100.30");
        assertThat(applicationQualificationMapper.selectListByApplicationId(application.getId())).singleElement()
                .satisfies(snapshot -> {
                    assertThat(snapshot.getRequired()).isTrue();
                    assertThat(java.util.regex.Pattern.matches(snapshot.getCertificateNoPattern(), "91350100M000100Y43")).isTrue();
                    assertThat(java.util.regex.Pattern.matches(snapshot.getCertificateNoPattern(), "00110000MA1FL8X123")).isFalse();
                });
    }

    @Test
    void submit_rejectsInvalidUnifiedSocialCreditCodeAndKeepsDraft() {
        ProductMerchantDO merchant = createMerchant(2020L, ProductMerchantStatusEnum.DRAFT.getStatus());
        createBusinessType("RETAIL");
        ProductMerchantApplicationDO application = createApplication(merchant, "RETAIL", "信用代码校验申请",
                "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        application.setCreditCode("bad-code");
        applicationMapper.updateById(application);

        assertThatThrownBy(() -> applicationService.submit(2020L, acceptedConsent(), "198.51.100.40"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_CREDIT_CODE_INVALID.getCode());

        assertThat(applicationMapper.selectById(application.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.DRAFT.getStatus());
    }

    @Test
    void submit_rejectsInvalidContactMobileAndKeepsDraft() {
        ProductMerchantDO merchant = createMerchant(2021L, ProductMerchantStatusEnum.DRAFT.getStatus());
        createBusinessType("RETAIL");
        ProductMerchantApplicationDO application = createApplication(merchant, "RETAIL", "手机号校验申请",
                "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        application.setContactMobile("12345");
        applicationMapper.updateById(application);

        assertThatThrownBy(() -> applicationService.submit(2021L, acceptedConsent(), "198.51.100.41"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_MOBILE_INVALID.getCode());

        assertThat(applicationMapper.selectById(application.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.DRAFT.getStatus());
    }

    @Test
    void submit_rejectsCreditCodeAlreadyUnderReviewAndKeepsDraft() {
        ProductMerchantDO existingMerchant = createMerchant(2022L, ProductMerchantStatusEnum.PENDING.getStatus());
        ProductMerchantDO newMerchant = createMerchant(2023L, ProductMerchantStatusEnum.DRAFT.getStatus());
        createBusinessType("RETAIL");
        createApplication(existingMerchant, "RETAIL", "已有待审主体", "INITIAL",
                ProductMerchantApplicationStatusEnum.PENDING.getStatus());
        ProductMerchantApplicationDO newApplication = createApplication(newMerchant, "RETAIL", "重复申请主体",
                "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus())
                .setCreditCode("91350100m000100y43");
        applicationMapper.updateById(newApplication);

        assertThatThrownBy(() -> applicationService.submit(2023L, acceptedConsent(), "198.51.100.42"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_CREDIT_CODE_EXISTS.getCode());

        assertThat(applicationMapper.selectById(newApplication.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        assertThat(merchantMapper.selectById(newMerchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.DRAFT.getStatus());
    }

    @Test
    void submit_rejectsCreditCodeAlreadyApprovedAndKeepsDraft() {
        ProductMerchantDO existingMerchant = createMerchant(2024L, ProductMerchantStatusEnum.APPROVED.getStatus());
        ProductMerchantDO newMerchant = createMerchant(2025L, ProductMerchantStatusEnum.DRAFT.getStatus());
        createBusinessType("RETAIL");
        createApplication(existingMerchant, "RETAIL", "已通过主体", "INITIAL",
                ProductMerchantApplicationStatusEnum.APPROVED.getStatus());
        ProductMerchantApplicationDO newApplication = createApplication(newMerchant, "RETAIL", "重复申请主体",
                "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());

        assertThatThrownBy(() -> applicationService.submit(2025L, acceptedConsent(), "198.51.100.43"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_CREDIT_CODE_EXISTS.getCode());

        assertThat(applicationMapper.selectById(newApplication.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        assertThat(merchantMapper.selectById(newMerchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.DRAFT.getStatus());
    }

    @Test
    void submit_ignoresApprovedLegacyApplicationWithoutCreditCode() {
        ProductMerchantDO legacyMerchant = createMerchant(2032L, ProductMerchantStatusEnum.APPROVED.getStatus());
        applicationMapper.insert(new ProductMerchantApplicationDO().setMerchantId(legacyMerchant.getId())
                .setOwnerAccountId(2032L).setVersionNo(1).setType("LEGACY")
                .setStatus(ProductMerchantApplicationStatusEnum.APPROVED.getStatus()));
        ProductMerchantDO merchant = createMerchant(2033L, ProductMerchantStatusEnum.DRAFT.getStatus());
        createBusinessType("RETAIL");
        ProductMerchantApplicationDO application = createApplication(merchant, "RETAIL", "正常申请", "INITIAL",
                ProductMerchantApplicationStatusEnum.DRAFT.getStatus());

        applicationService.submit(2033L, acceptedConsent(), "198.51.100.47");

        assertThat(applicationMapper.selectById(application.getId()).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.PENDING.getStatus());
    }

    @Test
    void submit_changeRetainsPreviouslyApprovedCodeDespiteHistoricalDuplicate() {
        createBusinessType("RETAIL");
        int approved = ProductMerchantApplicationStatusEnum.APPROVED.getStatus();
        ProductMerchantDO other = createMerchant(2028L, ProductMerchantStatusEnum.APPROVED.getStatus());
        createApplication(other, "RETAIL", "另一已入驻商家", "INITIAL", approved);
        ProductMerchantDO merchant = createMerchant(2029L, ProductMerchantStatusEnum.APPROVED.getStatus());
        ProductMerchantApplicationDO original = createApplication(merchant, "RETAIL", "已入驻商家", "INITIAL", approved);
        merchantMapper.updateById(new ProductMerchantDO().setId(merchant.getId()).setCreditCode(original.getCreditCode()));
        when(systemMerchantUserApi.bindMerchantId(2029L, merchant.getId())).thenReturn(CommonResult.success(true));

        Long draftId = applicationService.saveDraft(2029L, new ProductMerchantApplicationDraftReqVO()
                .setContactName("新联系人"));
        applicationService.submit(2029L, acceptedConsent(), "198.51.100.45");

        assertThat(applicationMapper.selectById(draftId).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.PENDING.getStatus());
    }

    @Test
    void submit_changeRejectsSwitchToAnotherMerchantsApprovedCode() {
        createBusinessType("RETAIL");
        int approved = ProductMerchantApplicationStatusEnum.APPROVED.getStatus();
        ProductMerchantDO other = createMerchant(2030L, ProductMerchantStatusEnum.APPROVED.getStatus());
        ProductMerchantApplicationDO otherApplication = createApplication(other, "RETAIL", "另一商家", "INITIAL", approved);
        ProductMerchantDO merchant = createMerchant(2031L, ProductMerchantStatusEnum.APPROVED.getStatus());
        String originalCode = "91310000MA1FL8X12C";
        merchantMapper.updateById(new ProductMerchantDO().setId(merchant.getId()).setCreditCode(originalCode));
        ProductMerchantApplicationDO original = createApplication(merchant, "RETAIL", "变更商家", "INITIAL", approved);
        applicationMapper.updateById(original.setCreditCode(originalCode));
        when(systemMerchantUserApi.bindMerchantId(2031L, merchant.getId())).thenReturn(CommonResult.success(true));
        Long draftId = applicationService.saveDraft(2031L, new ProductMerchantApplicationDraftReqVO()
                .setCreditCode(otherApplication.getCreditCode()));

        assertThatThrownBy(() -> applicationService.submit(2031L, acceptedConsent(), "198.51.100.46"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_CREDIT_CODE_EXISTS.getCode());
        assertThat(applicationMapper.selectById(draftId).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
    }

    @Test
    void submit_changeIgnoresOwnApprovalAndOtherMerchantsSupersededApproval() {
        createBusinessType("RETAIL");
        int approved = ProductMerchantApplicationStatusEnum.APPROVED.getStatus();
        ProductMerchantDO other = createMerchant(2026L, ProductMerchantStatusEnum.APPROVED.getStatus());
        createApplication(other, "RETAIL", "其他商家", "INITIAL", approved);
        applicationMapper.insert(new ProductMerchantApplicationDO().setMerchantId(other.getId())
                .setOwnerAccountId(2026L).setVersionNo(2).setType("CHANGE").setStatus(approved)
                .setCreditCode("91310000MA1FL8X12C"));

        ProductMerchantDO merchant = createMerchant(2027L, ProductMerchantStatusEnum.APPROVED.getStatus());
        ProductMerchantApplicationDO original = createApplication(merchant, "RETAIL", "本商家", "INITIAL", approved);
        when(systemMerchantUserApi.bindMerchantId(2027L, merchant.getId())).thenReturn(CommonResult.success(true));
        Long draftId = applicationService.saveDraft(2027L, new ProductMerchantApplicationDraftReqVO()
                .setName("变更后商家名称").setCreditCode(original.getCreditCode()));

        applicationService.submit(2027L, acceptedConsent(), "198.51.100.44");

        assertThat(applicationMapper.selectById(draftId).getStatus())
                .isEqualTo(ProductMerchantApplicationStatusEnum.PENDING.getStatus());
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.CHANGE_PENDING.getStatus());
    }

    @Test
    void submit_rechecksFileOwnershipAndExistence() {
        ProductMerchantDO merchant = createMerchant(2011L, ProductMerchantStatusEnum.DRAFT.getStatus());
        createBusinessType("RETAIL");
        ProductMerchantApplicationDO application = createApplication(merchant, "RETAIL", "文件已删除申请",
                "INITIAL", ProductMerchantApplicationStatusEnum.DRAFT.getStatus());
        requirementMapper.insert(new ProductMerchantQualificationRequirementDO().setBusinessType("RETAIL")
                .setCode("LICENSE").setName("执照").setRequired(true).setEnabled(true));
        applicationQualificationMapper.insert(new ProductMerchantApplicationQualificationDO()
                .setApplicationId(application.getId()).setCode("LICENSE").setFileId(55L));
        when(fileApi.isMerchantQualificationFileOwnedBy(55L, 2011L)).thenReturn(CommonResult.success(false));
        assertThatThrownBy(() -> applicationService.submit(2011L, acceptedConsent(), "198.51.100.31"))
                .extracting("code").isEqualTo(cn.iocoder.yudao.module.product.enums.ErrorCodeConstants
                        .MERCHANT_APPLICATION_FILE_INVALID.getCode());
        assertThat(applicationMapper.selectById(application.getId()).getStatus()).isZero();
    }

    @Test
    void approve_rejectsQualificationExpiredWhileWaitingForReview() {
        ProductMerchantDO merchant = createMerchant(2012L, ProductMerchantStatusEnum.PENDING.getStatus());
        ProductMerchantApplicationDO application = createApplication(merchant, "RETAIL", "等待期间过期申请",
                "INITIAL", ProductMerchantApplicationStatusEnum.PENDING.getStatus());
        applicationQualificationMapper.insert(new ProductMerchantApplicationQualificationDO()
                .setApplicationId(application.getId()).setCode("LICENSE").setFileId(55L)
                .setValidEnd(LocalDate.now().minusDays(1)));
        assertThatThrownBy(() -> applicationService.approve(application.getId(), 9001L))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_QUALIFICATION_REQUIRED.getCode());
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus())
                .isEqualTo(ProductMerchantStatusEnum.PENDING.getStatus());
    }

    @Test
    void saveDraft_recoversWhenRemoteCommitSucceedsButResponseIsLost() {
        createBusinessType("RETAIL");
        java.util.concurrent.atomic.AtomicReference<Long> remoteMerchantId = new java.util.concurrent.atomic.AtomicReference<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            Long merchantId = invocation.getArgument(1);
            // A separate connection must see the merchant: binding only runs after commit.
            try (var connection = dataSource.getConnection();
                 var statement = connection.prepareStatement("SELECT id FROM product_merchant WHERE owner_account_id = ?")) {
                statement.setLong(1, 2013L);
                try (var result = statement.executeQuery()) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getLong(1)).isEqualTo(merchantId);
                }
            }
            if (remoteMerchantId.compareAndSet(null, merchantId)) {
                throw new IllegalStateException("remote committed, response lost");
            }
            assertThat(merchantId).isEqualTo(remoteMerchantId.get());
            return CommonResult.success(true);
        }).when(systemMerchantUserApi).bindMerchantId(any(), any());
        var draft = new ProductMerchantApplicationDraftReqVO().setBusinessTypes(List.of("RETAIL"));
        assertThatThrownBy(() -> applicationService.saveDraft(2013L, draft)).isInstanceOf(RuntimeException.class);
        applicationService.saveDraft(2013L, draft);
        assertThat(merchantMapper.selectByOwnerAccountId(2013L).getId()).isEqualTo(remoteMerchantId.get());
    }

    @Test
    void submit_omittedOptionalQualificationDoesNotRequireNumberOrDates() {
        ProductMerchantDO merchant = createMerchant(2014L, ProductMerchantStatusEnum.DRAFT.getStatus());
        createBusinessType("RETAIL");
        var application = createApplication(merchant, "RETAIL", "可选资质申请", "INITIAL", 0);
        requirementMapper.insert(new ProductMerchantQualificationRequirementDO().setBusinessType("RETAIL")
                .setCode("OPTIONAL").setName("可选证件").setRequired(false).setEnabled(true)
                .setCertificateNoRequired(true).setValidityRequired(true));
        applicationQualificationMapper.insert(new ProductMerchantApplicationQualificationDO()
                .setApplicationId(application.getId()).setCode("OPTIONAL"));
        applicationService.submit(2014L, acceptedConsent(), "198.51.100.32");
        assertThat(applicationMapper.selectById(application.getId()).getStatus()).isEqualTo(10);
        assertThat(applicationQualificationMapper.selectListByApplicationId(application.getId())).isEmpty();
    }

    @Test
    void submit_providedOptionalQualificationRequiresCompleteEvidence() {
        ProductMerchantDO merchant = createMerchant(2015L, ProductMerchantStatusEnum.DRAFT.getStatus());
        createBusinessType("RETAIL");
        var application = createApplication(merchant, "RETAIL", "不完整可选资质申请", "INITIAL", 0);
        requirementMapper.insert(new ProductMerchantQualificationRequirementDO().setBusinessType("RETAIL")
                .setCode("OPTIONAL").setName("可选证件").setRequired(false).setEnabled(true)
                .setCertificateNoRequired(true).setValidityRequired(true));
        applicationQualificationMapper.insert(new ProductMerchantApplicationQualificationDO()
                .setApplicationId(application.getId()).setCode("OPTIONAL").setFileId(55L));
        assertThatThrownBy(() -> applicationService.submit(2015L, acceptedConsent(), "198.51.100.32"))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_QUALIFICATION_REQUIRED.getCode());
    }

    @Test
    void businessType_invalidPatternRollsBackConfigurationUpdate() {
        var type = createBusinessType("RETAIL");
        requirementMapper.insert(new ProductMerchantQualificationRequirementDO().setBusinessType("RETAIL")
                .setCode("LICENSE").setName("旧规则").setEnabled(true).setCertificateNoPattern("[0-9]+"));
        var request = new cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantBusinessTypeSaveReqVO()
                .setId(type.getId()).setCode("RETAIL").setName("修改后的名称")
                .setRequirements(List.of(new cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantQualificationRequirementSaveReqVO()
                        .setCode("LICENSE").setName("非法规则").setCertificateNoPattern("[")));
        assertThatThrownBy(() -> businessTypeService.save(request)).isInstanceOf(RuntimeException.class);
        assertThat(businessTypeMapper.selectById(type.getId()).getName()).isEqualTo(type.getName());
        assertThat(requirementMapper.selectEnabledListByBusinessType("RETAIL")).singleElement()
                .satisfies(rule -> assertThat(rule.getCertificateNoPattern()).isEqualTo("[0-9]+"));
    }

    @Test
    void legacy_pendingMerchantMustRepairThroughRegisteredAccount() {
        var merchant = createMerchant(null, 10);
        var legacy = createApplication(merchant, "LEGACY", "历史待审", "LEGACY", 10);
        assertThatThrownBy(() -> applicationService.approve(legacy.getId(), 9001L))
                .extracting("code").isEqualTo(MERCHANT_APPLICATION_STATUS_ERROR.getCode());
        when(systemMerchantUserApi.canBindMerchant(2016L, merchant.getId(), null)).thenReturn(CommonResult.success(true));
        when(systemMerchantUserApi.bindMerchantId(2016L, merchant.getId())).thenReturn(CommonResult.success(true));
        applicationService.bindLegacyAccount(merchant.getId(), 2016L, 9001L);
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus()).isEqualTo(30);
        createBusinessType("RETAIL");
        Long repairId = applicationService.saveDraft(2016L, new ProductMerchantApplicationDraftReqVO()
                .setBusinessTypes(List.of("RETAIL")).setQualifications(List.of()));
        assertThat(applicationMapper.selectById(repairId).getVersionNo()).isEqualTo(2);
        assertThat(applicationMapper.selectById(legacy.getId()).getStatus()).isEqualTo(10);
        applicationService.submit(2016L, acceptedConsent(), "198.51.100.33");
        applicationService.approve(repairId, 9001L);
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus()).isEqualTo(20);
        assertThat(reviewRecordMapper.selectListByMerchantId(merchant.getId())).hasSize(3);
    }

    @Test
    void legacy_bindingRejectsUnavailableOrAlreadyBoundAccount() {
        var merchant = createMerchant(null, 0);
        createApplication(merchant, "LEGACY", "历史草稿", "LEGACY", 0);
        when(systemMerchantUserApi.canBindMerchant(2017L, merchant.getId(), null)).thenReturn(CommonResult.success(false));
        assertThatThrownBy(() -> applicationService.bindLegacyAccount(merchant.getId(), 2017L, 9001L)).isInstanceOf(RuntimeException.class);
        assertThat(merchantMapper.selectById(merchant.getId()).getOwnerAccountId()).isNull();
        assertThat(reviewRecordMapper.selectListByMerchantId(merchant.getId())).isEmpty();
    }

    @Test
    void get_presignFailureDoesNotPreventReviewAndNeverExposesLegacyUrl() {
        var merchant = createMerchant(2018L, 10);
        var application = createApplication(merchant, "RETAIL", "待审资料", "INITIAL", 10);
        applicationQualificationMapper.insert(new ProductMerchantApplicationQualificationDO()
                .setApplicationId(application.getId()).setCode("LICENSE").setFileId(56L)
                .setLegacyFileUrl("https://legacy.example.test/private-license"));
        when(fileApi.presignGetUrl(56L, 900)).thenThrow(new IllegalStateException("storage unavailable"));

        var detail = applicationService.get(application.getId());

        assertThat(detail.getCurrentOwnerAccountId()).isEqualTo(2018L);
        assertThat(detail.getQualifications()).singleElement().satisfies(item -> {
            assertThat(item.getPreviewUnavailable()).isTrue();
            assertThat(item.getPreviewUrl()).isNull();
        });
        assertThat(cn.iocoder.yudao.framework.common.util.json.JsonUtils.toJsonString(detail))
                .doesNotContain("legacy.example.test");
        applicationService.reject(application.getId(), "请重新上传可核验的证件", 9001L);
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus()).isEqualTo(30);
    }

    @Test
    void approveAssignsPersistedMerchantTenantAndRollsBackFailure() {
        ProductMerchantDO merchant = createMerchant(2022L, ProductMerchantStatusEnum.PENDING.getStatus());
        merchant.setTenantId(71L);
        merchantMapper.updateById(merchant);
        var application = createApplication(merchant, "RETAIL", "租户归属", "INITIAL", 10);
        when(systemMerchantUserApi.bindApprovedMerchant(2022L, merchant.getId(), 71L))
                .thenReturn(CommonResult.success(false), CommonResult.success(true));

        assertThatThrownBy(() -> applicationService.approve(application.getId(), 9001L))
                .extracting("code").isEqualTo(cn.iocoder.yudao.module.product.enums.ErrorCodeConstants
                        .MERCHANT_IDENTITY_BIND_FAILED.getCode());
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus()).isEqualTo(10);
        applicationService.approve(application.getId(), 9001L);
        assertThat(merchantMapper.selectById(merchant.getId()).getStatus()).isEqualTo(20);
    }

    @Test
    void linkApprovedLegacyMerchantAssignsItsPersistedTenant() {
        ProductMerchantDO merchant = createMerchant(null, ProductMerchantStatusEnum.APPROVED.getStatus());
        merchant.setTenantId(71L);
        merchantMapper.updateById(merchant);
        createApplication(merchant, "LEGACY", "已审核历史商家", "LEGACY", 20);
        when(systemMerchantUserApi.canBindMerchant(2022L, merchant.getId(), 71L))
                .thenReturn(CommonResult.success(true));
        when(systemMerchantUserApi.bindApprovedMerchant(2022L, merchant.getId(), 71L))
                .thenReturn(CommonResult.success(true));

        applicationService.bindLegacyAccount(merchant.getId(), 2022L, 9001L);

        assertThat(merchantMapper.selectById(merchant.getId()).getOwnerAccountId()).isEqualTo(2022L);
        verify(systemMerchantUserApi).bindApprovedMerchant(2022L, merchant.getId(), 71L);
    }

    private ProductMerchantDO createMerchant(Long ownerAccountId, Integer status) {
        ProductMerchantDO merchant = new ProductMerchantDO().setOwnerAccountId(ownerAccountId)
                .setName("原店铺名称").setStoreName("原店铺名称").setStatus(status);
        merchantMapper.insert(merchant);
        return merchant;
    }

    private ProductMerchantBusinessTypeDO createBusinessType(String code) {
        ProductMerchantBusinessTypeDO businessType = new ProductMerchantBusinessTypeDO()
                .setCode(code).setName("零售").setEnabled(true);
        businessTypeMapper.insert(businessType);
        return businessType;
    }

    private ProductMerchantApplicationSubmitReqVO acceptedConsent() {
        return new ProductMerchantApplicationSubmitReqVO().setAgreementVersion("merchant-agreement-2026-10")
                .setPrivacyPolicyVersion("privacy-policy-2026-10").setAccepted(true);
    }

    private ProductMerchantApplicationDO createApplication(ProductMerchantDO merchant, String businessType,
                                                             String merchantName, String type, Integer status) {
        ProductMerchantApplicationDO application = new ProductMerchantApplicationDO()
                .setMerchantId(merchant.getId()).setOwnerAccountId(merchant.getOwnerAccountId())
                .setVersionNo(1).setType(type).setStatus(status).setBusinessType(businessType)
                .setMerchantName(merchantName).setStoreName(merchantName).setCompanyName("测试企业")
                .setCreditCode("91350100M000100Y43").setLegalPerson("张三")
                .setContactName("李四").setContactMobile("13800138000");
        applicationMapper.insert(application);
        return application;
    }
}
