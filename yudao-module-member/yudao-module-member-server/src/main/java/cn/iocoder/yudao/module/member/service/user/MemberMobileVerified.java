package cn.iocoder.yudao.module.member.service.user;

/** Published after successful SMS or WeChat phone verification. */
public record MemberMobileVerified(Long userId, String mobile) { }
