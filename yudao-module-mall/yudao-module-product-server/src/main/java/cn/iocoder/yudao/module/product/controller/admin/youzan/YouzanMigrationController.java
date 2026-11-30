package cn.iocoder.yudao.module.product.controller.admin.youzan;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.service.youzan.YouzanCatalogService;
import cn.iocoder.yudao.module.product.service.youzan.YouzanMigrationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequiredArgsConstructor
@RequestMapping("/product/youzan-import/migration")
@PreAuthorize("@ss.hasPermission('product:youzan:import')")
public class YouzanMigrationController {
    private final YouzanMigrationService migration;

    @GetMapping("/preview")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<YouzanMigrationService.Preview> preview(@RequestParam UUID batchId) throws Exception {
        return success(migration.preview(batchId));
    }

    @PostMapping("/start")
    @PreAuthorize("@ss.hasPermission('product:youzan:import') and @ss.hasPermission('product:spu:create')")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<YouzanMigrationService.Progress> start(@RequestParam UUID batchId,
            @RequestBody YouzanCatalogService.Options options) throws Exception {
        return success(migration.start(batchId, options));
    }

    @GetMapping("/progress")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<YouzanMigrationService.Progress> progress(@RequestParam UUID batchId) throws Exception {
        return success(migration.progress(batchId));
    }

    @PostMapping("/retry")
    @PreAuthorize("@ss.hasPermission('product:youzan:import') and @ss.hasPermission('product:spu:create')")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    public CommonResult<YouzanMigrationService.Progress> retry(@RequestParam UUID batchId, @RequestParam String product) throws Exception {
        return success(migration.retry(batchId, product));
    }
}
