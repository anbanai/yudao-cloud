package cn.iocoder.yudao.module.infra.controller.admin.share;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.infra.controller.admin.share.vo.ShareCoverConfigRespVO;
import cn.iocoder.yudao.module.infra.controller.admin.share.vo.ShareCoverSaveReqVO;
import cn.iocoder.yudao.module.infra.dal.dataobject.config.ConfigDO;
import cn.iocoder.yudao.module.infra.service.config.ConfigService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.module.infra.enums.ErrorCodeConstants.CONFIG_NOT_EXISTS;

@Tag(name = "商城基础 - 小程序分享封面")
@RestController
@RequestMapping("/infra/share-cover")
@Validated
public class ShareCoverController {

    @Resource
    private ConfigService configService;
    @Resource
    private ObjectMapper objectMapper;

    @GetMapping("/get")
    @Operation(summary = "获取小程序分享封面配置")
    public CommonResult<ShareCoverConfigRespVO> getConfig() {
        ConfigDO config = configService.getConfigByKey(ConfigService.SHARE_COVER_KEY);
        if (config == null || config.getValue() == null || config.getValue().trim().isEmpty()) {
            return success(new ShareCoverConfigRespVO());
        }
        try {
            return success(objectMapper.readValue(config.getValue(), ShareCoverConfigRespVO.class));
        } catch (JsonProcessingException ex) {
            throw exception(CONFIG_NOT_EXISTS);
        }
    }

    @PutMapping("/save")
    @Operation(summary = "保存小程序分享封面配置")
    @PreAuthorize("@ss.hasPermission('infra:share-cover:save')")
    public CommonResult<Boolean> saveConfig(@Valid @RequestBody ShareCoverSaveReqVO reqVO) {
        configService.saveShareCover(reqVO);
        return success(true);
    }
}
