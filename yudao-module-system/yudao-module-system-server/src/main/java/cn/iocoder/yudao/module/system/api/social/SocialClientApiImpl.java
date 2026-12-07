package cn.iocoder.yudao.module.system.api.social;

import cn.binarywang.wx.miniapp.bean.WxMaPhoneNumberInfo;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.system.api.social.dto.*;
import cn.iocoder.yudao.module.system.enums.social.SocialTypeEnum;
import cn.iocoder.yudao.module.system.service.social.SocialClientService;
import cn.iocoder.yudao.module.system.service.social.SocialUserService;
import lombok.extern.slf4j.Slf4j;
import me.chanjar.weixin.common.bean.WxJsapiSignature;
import me.chanjar.weixin.common.bean.subscribemsg.TemplateInfo;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;

import java.util.List;

import static cn.hutool.core.collection.CollUtil.findOne;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;

/**
 * 社交应用的 API 实现类
 *
 * @author 芋道源码
 */
@RestController
@Validated
@Slf4j
public class SocialClientApiImpl implements SocialClientApi {

    @Resource
    private SocialClientService socialClientService;
    @Resource
    private SocialUserService socialUserService;

    @Override
    public CommonResult<String> getAuthorizeUrl(Integer socialType, Integer userType, String redirectUri) {
        return success(socialClientService.getAuthorizeUrl(socialType, userType, redirectUri));
    }

    @Override
    public CommonResult<SocialWxJsapiSignatureRespDTO> createWxMpJsapiSignature(Integer userType, String url) {
        WxJsapiSignature signature = socialClientService.createWxMpJsapiSignature(userType, url);
        return success(BeanUtils.toBean(signature, SocialWxJsapiSignatureRespDTO.class));
    }

    @Override
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<SocialWxPhoneNumberInfoRespDTO> getWxMaPhoneNumberInfo(Integer userType, String phoneCode) {
        WxMaPhoneNumberInfo info = socialClientService.getWxMaPhoneNumberInfo(userType, phoneCode);
        return success(BeanUtils.toBean(info, SocialWxPhoneNumberInfoRespDTO.class));
    }

    @Override
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<SocialWxPhoneNumberInfoRespDTO> exchangeWxMaPhoneNumber(Integer userType, String phoneCode) {
        return getWxMaPhoneNumberInfo(userType, phoneCode);
    }

    @Override
    public CommonResult<byte[]> getWxaQrcode(SocialWxQrcodeReqDTO reqVO) {
        return success(socialClientService.getWxaQrcode(reqVO));
    }

    @Override
    public CommonResult<List<SocialWxaSubscribeTemplateRespDTO>> getWxaSubscribeTemplateList(Integer userType) {
        List<TemplateInfo> list = socialClientService.getSubscribeTemplateList(userType);
        return success(convertList(list, item -> BeanUtils.toBean(item, SocialWxaSubscribeTemplateRespDTO.class).setId(item.getPriTmplId())));
    }

    @Override
    public CommonResult<Boolean> sendWxaSubscribeMessage(SocialWxaSubscribeMessageSendReqDTO reqDTO) {
        // 1.1 获得订阅模版列表
        List<TemplateInfo> templateList = socialClientService.getSubscribeTemplateList(reqDTO.getUserType());
        if (CollUtil.isEmpty(templateList)) {
            log.warn("[sendSubscribeMessage][reqDTO({}) 发送订阅消息失败，原因：没有找到订阅模板]", reqDTO);
            return success(false);
        }
        // 1.2 获得需要使用的模版
        TemplateInfo template = findOne(templateList, item ->
                ObjUtil.equal(item.getTitle(), reqDTO.getTemplateTitle()));
        if (template == null) {
            log.warn("[sendWxaSubscribeMessage][reqDTO({}) 发送订阅消息失败，原因：没有找到订阅模板]", reqDTO);
            return success(false);
        }

        // 2. 获得社交用户
        SocialUserRespDTO socialUser = socialUserService.getSocialUserByUserId(reqDTO.getUserType(), reqDTO.getUserId(),
                SocialTypeEnum.WECHAT_MINI_PROGRAM.getType());
        if (ObjUtil.isNull(socialUser) || StrUtil.isBlankIfStr(socialUser.getOpenid())) {
            log.warn("[sendWxaSubscribeMessage][reqDTO({}) 发送订阅消息失败，原因：会员 openid 缺失]", reqDTO);
            return success(false);
        }

        // 3. 发送订阅消息
        socialClientService.sendSubscribeMessage(reqDTO, template.getPriTmplId(), socialUser.getOpenid());
        return success(true);
    }

    @Override
    public CommonResult<Boolean> uploadWxaOrderShippingInfo(Integer userType, SocialWxaOrderUploadShippingInfoReqDTO reqDTO) {
        socialClientService.uploadWxaOrderShippingInfo(userType, reqDTO);
        return success(true);
    }

    @Override
    public CommonResult<SocialWxaShippingOrderDTO.Result> queryWxaShippingOrder(SocialWxaShippingOrderDTO.Query request) {
        return success(socialClientService.queryWxaShippingOrder(request.appId(), request.orderKey()));
    }

    @Override
    public CommonResult<SocialWxaShippingOrderDTO.Result> uploadWxaShippingOrder(SocialWxaShippingOrderDTO.Upload request) {
        return success(socialClientService.uploadWxaShippingOrder(request));
    }

    @Override
    public CommonResult<Boolean> notifyWxaOrderConfirmReceive(Integer userType, SocialWxaOrderNotifyConfirmReceiveReqDTO reqDTO) {
        socialClientService.notifyWxaOrderConfirmReceive(userType, reqDTO);
        return success(true);
    }

    @Override
    public CommonResult<String> traceWxaWaybill(Integer userType, SocialWxaWaybillTraceReqDTO reqDTO) {
        return success(socialClientService.traceWxaWaybill(userType, reqDTO));
    }

    @Override
    public CommonResult<List<SocialWxaExpressAccountRespDTO>> getWxaExpressAccountList(Integer userType) {
        return success(socialClientService.getWxaExpressAccountList(userType));
    }

    @Override
    public CommonResult<List<SocialWxaExpressDeliveryRespDTO>> getWxaExpressDeliveryList(Integer userType) {
        return success(socialClientService.getWxaExpressDeliveryList(userType));
    }

    @Override
    public CommonResult<SocialWxaExpressOrderRespDTO> addWxaExpressOrder(Integer userType,
                                                                           SocialWxaExpressAddOrderReqDTO reqDTO) {
        return success(socialClientService.addWxaExpressOrder(userType, reqDTO));
    }

    @Override
    public CommonResult<SocialWxaExpressOrderRespDTO> getWxaExpressOrder(Integer userType,
                                                                           SocialWxaExpressOrderQueryReqDTO reqDTO) {
        return success(socialClientService.getWxaExpressOrder(userType, reqDTO));
    }

    @Override
    public CommonResult<List<SocialWxaExpressOrderRespDTO>> batchGetWxaExpressOrder(Integer userType,
                                                                                      List<SocialWxaExpressOrderQueryReqDTO> reqDTO) {
        return success(socialClientService.batchGetWxaExpressOrder(userType, reqDTO));
    }

    @Override
    public CommonResult<Boolean> cancelWxaExpressOrder(Integer userType,
                                                       SocialWxaExpressOrderQueryReqDTO reqDTO) {
        socialClientService.cancelWxaExpressOrder(userType, reqDTO);
        return success(true);
    }

    @Override
    public CommonResult<SocialWxaExpressPathRespDTO> getWxaExpressPath(Integer userType,
                                                                         SocialWxaExpressOrderQueryReqDTO reqDTO) {
        return success(socialClientService.getWxaExpressPath(userType, reqDTO));
    }

    @Override
    public CommonResult<Boolean> updateWxaExpressPrinter(Integer userType,
                                                         SocialWxaExpressPrinterUpdateReqDTO reqDTO) {
        socialClientService.updateWxaExpressPrinter(userType, reqDTO);
        return success(true);
    }

    @Override
    public CommonResult<SocialWxaExpressPrinterRespDTO> getWxaExpressPrinter(Integer userType) {
        return success(socialClientService.getWxaExpressPrinter(userType));
    }

}
