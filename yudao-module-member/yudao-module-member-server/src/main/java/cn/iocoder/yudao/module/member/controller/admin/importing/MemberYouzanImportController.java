package cn.iocoder.yudao.module.member.controller.admin.importing;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.service.importing.MemberYouzanImportService;
import cn.iocoder.yudao.module.member.service.importing.YouzanCustomerImportRules;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 有赞客户积分导入")
@RestController
@RequestMapping("/member/youzan-import")
@Validated
public class MemberYouzanImportController {

    @Resource
    private MemberYouzanImportService importService;

    @GetMapping("/merchants")
    @Operation(summary = "获得当前操作人授权的有赞会员导入商家编号")
    @PreAuthorize("@ss.hasPermission('member:youzan-import:import')")
    public CommonResult<List<String>> getAuthorizedMerchantIds() {
        return success(importService.listAuthorizedMerchantIds());
    }

    @GetMapping("/template")
    @Operation(summary = "下载有赞客户积分导入 CSV 表头")
    @PreAuthorize("@ss.hasPermission('member:youzan-import:query')")
    public void downloadTemplate(HttpServletResponse response) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''youzan-customer-template.csv");
        response.getOutputStream().write("\uFEFF".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        response.getOutputStream().write((String.join(",", YouzanCustomerImportRules.HEADERS) + "\r\n")
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @PostMapping("/preview")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "上传并校验有赞客户积分和等级快照")
    @PreAuthorize("@ss.hasPermission('member:youzan-import:import')")
    public CommonResult<MemberYouzanImportService.PreviewResult> preview(@RequestParam("file") MultipartFile file,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam(value = "updatePoints", defaultValue = "true") boolean updatePoints,
            @RequestParam(value = "updateLevel", defaultValue = "true") boolean updateLevel) throws IOException {
        return success(importService.preview(file, merchantId, updatePoints, updateLevel));
    }

    @PostMapping("/confirm")
    @Operation(summary = "确认客户导入，为匹配的现有会员更新积分和等级")
    @PreAuthorize("@ss.hasPermission('member:youzan-import:import')")
    public CommonResult<MemberYouzanImportService.ImportResult> confirm(@RequestParam("batchId") Long batchId) {
        return success(importService.confirm(batchId));
    }

    @GetMapping("/result")
    @Operation(summary = "查询有赞客户积分导入批次结果")
    @PreAuthorize("@ss.hasAnyPermissions('member:youzan-import:query', 'member:youzan-import:import')")
    public CommonResult<MemberYouzanImportService.ImportResult> getResult(@RequestParam("batchId") Long batchId) {
        return success(importService.getResult(batchId));
    }
}
