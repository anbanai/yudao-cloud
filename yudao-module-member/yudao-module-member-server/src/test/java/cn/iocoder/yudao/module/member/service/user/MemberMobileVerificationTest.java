package cn.iocoder.yudao.module.member.service.user;

import cn.iocoder.yudao.module.member.controller.app.user.vo.AppMemberUserUpdateMobileByWeixinReqVO;
import cn.iocoder.yudao.module.member.controller.app.user.vo.AppMemberUserUpdateMobileReqVO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberUserMapper;
import cn.iocoder.yudao.module.system.api.sms.SmsCodeApi;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxPhoneNumberInfoRespDTO;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberMobileVerificationTest {
    @Mock MemberUserMapper users;
    @Mock SmsCodeApi sms;
    @Mock SocialClientApi weixin;
    @Mock ApplicationEventPublisher events;
    @InjectMocks MemberUserServiceImpl service;

    @ParameterizedTest
    @CsvSource({"sms,1", "sms,0", "weixin,1", "weixin,0"})
    void publishesOnlyAfterSavingVerifiedMobile(String channel, int updated) {
        String mobile = "13900000000";
        when(users.updateById(any(MemberUserDO.class))).thenReturn(updated);
        if ("sms".equals(channel)) {
            when(users.selectById(1L)).thenReturn(new MemberUserDO().setId(1L));
            when(sms.useSmsCode(any())).thenReturn(success(true));
            var request = new AppMemberUserUpdateMobileReqVO();
            request.setMobile(mobile);
            request.setCode("123456");
            service.updateUserMobile(1L, request);
        } else {
            var phone = new SocialWxPhoneNumberInfoRespDTO().setCountryCode("86")
                    .setPhoneNumber("+86" + mobile).setPurePhoneNumber(mobile);
            when(weixin.getWxMaPhoneNumberInfo(any(), eq("code"))).thenReturn(success(phone));
            var request = new AppMemberUserUpdateMobileByWeixinReqVO();
            request.setCode("code");
            service.updateUserMobileByWeixin(1L, request);
        }
        verify(users).updateById(argThat((MemberUserDO user) -> mobile.equals(user.getMobile())));
        verify(events, times(updated)).publishEvent(new MemberMobileVerified(1L, mobile));
    }
}
