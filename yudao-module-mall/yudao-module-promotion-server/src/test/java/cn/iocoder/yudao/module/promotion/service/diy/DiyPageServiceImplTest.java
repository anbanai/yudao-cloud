package cn.iocoder.yudao.module.promotion.service.diy;

import cn.iocoder.yudao.module.promotion.controller.admin.diy.vo.page.DiyPageCreateReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyPageDO;
import cn.iocoder.yudao.module.promotion.dal.mysql.diy.DiyPageMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DiyPageServiceImplTest {

    @Mock
    private DiyPageMapper diyPageMapper;

    @InjectMocks
    private DiyPageServiceImpl diyPageService;

    @Test
    void createDiyPage_preservesProvidedInitialProperty() {
        when(diyPageMapper.selectByNameAndTemplateIdIsNull("会员商城")).thenReturn(null);
        doAnswer(invocation -> {
            DiyPageDO page = invocation.getArgument(0);
            page.setId(10L);
            return 1;
        }).when(diyPageMapper).insert(any(DiyPageDO.class));
        DiyPageCreateReqVO request = new DiyPageCreateReqVO();
        request.setName("会员商城");
        request.setProperty("{\"components\":[{\"id\":\"MemberShop\"}]}");

        assertEquals(10L, diyPageService.createDiyPage(request));

        ArgumentCaptor<DiyPageDO> captor = ArgumentCaptor.forClass(DiyPageDO.class);
        verify(diyPageMapper).insert(captor.capture());
        assertEquals(request.getProperty(), captor.getValue().getProperty());
    }

    @Test
    void createDiyPage_defaultsToEmptyPropertyForLegacyRequests() {
        when(diyPageMapper.selectByNameAndTemplateIdIsNull("普通页面")).thenReturn(null);
        doAnswer(invocation -> {
            DiyPageDO page = invocation.getArgument(0);
            page.setId(11L);
            return 1;
        }).when(diyPageMapper).insert(any(DiyPageDO.class));
        DiyPageCreateReqVO request = new DiyPageCreateReqVO();
        request.setName("普通页面");

        diyPageService.createDiyPage(request);

        ArgumentCaptor<DiyPageDO> captor = ArgumentCaptor.forClass(DiyPageDO.class);
        verify(diyPageMapper).insert(captor.capture());
        assertEquals("{}", captor.getValue().getProperty());
    }
}
