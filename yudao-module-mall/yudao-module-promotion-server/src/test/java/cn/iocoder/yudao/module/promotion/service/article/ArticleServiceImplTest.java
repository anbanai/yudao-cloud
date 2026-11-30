package cn.iocoder.yudao.module.promotion.service.article;

import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.promotion.controller.admin.article.vo.article.ArticleBaseVO;
import cn.iocoder.yudao.module.promotion.controller.admin.article.vo.article.ArticleCreateReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.article.vo.article.ArticleUpdateReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.article.ArticleCategoryDO;
import jakarta.annotation.Resource;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@Import(ArticleServiceImpl.class)
class ArticleServiceImplTest extends BaseDbUnitTest {

    @Resource
    private ArticleService service;
    @MockBean
    private ArticleCategoryService categoryService;

    @Test
    void testSaveArticle_optionalProductRoundTrip() {
        when(categoryService.getArticleCategory(1L)).thenReturn(new ArticleCategoryDO());
        ArticleCreateReqVO create = fillArticle(new ArticleCreateReqVO());
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(create)).isEmpty();
        }
        Long id = service.createArticle(create);
        assertThat(service.getArticle(id).getSpuId()).isZero();

        ArticleUpdateReqVO update = fillArticle(new ArticleUpdateReqVO());
        update.setId(id);
        update.setSpuId(123L);
        service.updateArticle(update);
        assertThat(service.getArticle(id).getSpuId()).isEqualTo(123L);

        update.setSpuId(0L);
        service.updateArticle(update);
        assertThat(service.getArticle(id).getSpuId()).isZero();
    }

    private <T extends ArticleBaseVO> T fillArticle(T article) {
        article.setCategoryId(1L);
        article.setTitle("茶器");
        article.setPicUrl("/cover.png");
        article.setContent("文章内容");
        article.setSort(1);
        article.setStatus(0);
        article.setRecommendHot(false);
        article.setRecommendBanner(false);
        return article;
    }

}
