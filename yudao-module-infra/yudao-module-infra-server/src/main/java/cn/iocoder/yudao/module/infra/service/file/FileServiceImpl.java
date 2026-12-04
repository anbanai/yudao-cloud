package cn.iocoder.yudao.module.infra.service.file;

import cn.hutool.core.date.LocalDateTimeUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.http.HttpUtils;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.file.FileCreateReqVO;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.file.FilePageReqVO;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.file.FilePresignedUrlRespVO;
import cn.iocoder.yudao.module.infra.dal.dataobject.file.FileDO;
import cn.iocoder.yudao.module.infra.dal.mysql.file.FileMapper;
import cn.iocoder.yudao.module.infra.framework.file.core.client.FileClient;
import cn.iocoder.yudao.module.infra.framework.file.core.utils.FilePathUtils;
import cn.iocoder.yudao.module.infra.framework.file.core.utils.FileTypeUtils;
import cn.iocoder.yudao.module.infra.framework.file.core.utils.FileUploadPolicy;
import cn.iocoder.yudao.module.infra.enums.FileUploadSceneEnum;
import com.google.common.annotations.VisibleForTesting;
import jakarta.annotation.Resource;
import lombok.SneakyThrows;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static cn.hutool.core.date.DatePattern.PURE_DATE_PATTERN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.infra.enums.ErrorCodeConstants.FILE_NOT_EXISTS;
import static cn.iocoder.yudao.module.infra.enums.ErrorCodeConstants.FILE_PRIVATE_MASTER_NOT_EXISTS;
import static cn.iocoder.yudao.module.infra.enums.ErrorCodeConstants.FILE_PUBLIC_MASTER_NOT_EXISTS;
import static cn.iocoder.yudao.module.infra.enums.ErrorCodeConstants.FILE_UPLOAD_SCENE_DIRECT_UPLOAD_NOT_SUPPORTED;

/**
 * 文件 Service 实现类
 *
 * @author 芋道源码
 */
@Service
public class FileServiceImpl implements FileService {

    private static final int PRIVATE_GET_URL_EXPIRATION_SECONDS = 15 * 60;

    /**
     * 上传文件的前缀，是否包含日期（yyyyMMdd）
     *
     * 目的：按照日期，进行分目录
     */
    static boolean PATH_PREFIX_DATE_ENABLE = true;
    /**
     * 上传文件的后缀，是否启用
     *
     * 算法：当前时间戳（毫秒）+ 5 位随机数；目的是保证文件的唯一性，避免覆盖
     * 定制：可按需调整成 UUID、或者其他方式
     */
    static boolean PATH_SUFFIX_TIMESTAMP_ENABLE = true;
    /**
     * 后缀是否作为上级目录
     *
     * true：{@code yyyyMMdd/<后缀>/原文件名.ext}；保留原文件名
     * false：{@code yyyyMMdd/原文件名_<后缀>.ext}；后缀拼到文件名
     */
    static boolean PATH_SUFFIX_AS_DIRECTORY = true;

    @Resource
    private FileConfigService fileConfigService;

    @Resource
    private FileMapper fileMapper;

    @Override
    public PageResult<FileDO> getFilePage(FilePageReqVO pageReqVO) {
        return fileMapper.selectPage(pageReqVO);
    }

    @Override
    @SneakyThrows
    public String createFile(byte[] content, String name, String directory, String type) {
        return createFile(content, name, directory, type, FileUploadSceneEnum.GENERAL);
    }

    @Override
    @SneakyThrows
    public String createFile(byte[] content, String name, String directory, String type, FileUploadSceneEnum scene) {
        FileUploadPolicy.validateImage(scene, name, content, type);
        if (scene != null && scene != FileUploadSceneEnum.GENERAL) {
            type = FileUploadPolicy.getImageType(content);
        }
        FileClient client = getPublicMasterFileClient();
        return createFile(client, content, name, directory, type, false, scene).getUrl();
    }

    @Override
    @SneakyThrows
    @Transactional(rollbackFor = Exception.class)
    public FileDO createPrivateFile(byte[] content, String name, String directory, String type) {
        FileClient client = fileConfigService.getPrivateMasterFileClientForShare();
        if (client == null || !client.isPrivatePresignedGetSupported()) {
            throw exception(FILE_PRIVATE_MASTER_NOT_EXISTS);
        }
        return createFile(client, content, name, directory, type, true, FileUploadSceneEnum.GENERAL);
    }

    private FileDO createFile(FileClient client, byte[] content, String name, String directory, String type,
                              boolean removeUrlQuery, FileUploadSceneEnum scene) throws Exception {
        // 1.1 处理 name 的合法性，禁止携带目录路径
        name = FilePathUtils.validateFileName(name);

        // 1.2.1 处理 type 为空的情况
        boolean detectType = StrUtil.isEmpty(type)
                || (scene != null && scene != FileUploadSceneEnum.GENERAL
                && "application/octet-stream".equalsIgnoreCase(StrUtil.subBefore(type, ";", true).trim()));
        if (detectType) {
            type = FileTypeUtils.getMineType(content, name);
        }
        // 1.2.2 处理 name 为空的情况
        if (StrUtil.isEmpty(name)) {
            name = DigestUtil.sha256Hex(content);
        }
        if (StrUtil.isEmpty(FileUtil.extName(name))) {
            // 如果 name 没有后缀 type，则补充后缀
            String extension = FileTypeUtils.getExtension(type);
            if (StrUtil.isNotEmpty(extension)) {
                name = name + extension;
            }
        }

        // 2.1 生成上传的 path，需要保证唯一
        String path = generateUploadPath(name, directory);
        // 2.2 上传到文件存储器
        String url = client.upload(content, path, type);
        if (removeUrlQuery) {
            url = HttpUtils.removeUrlQuery(url);
        }

        // 3. 保存到数据库
        FileDO file = new FileDO().setConfigId(client.getId())
                .setName(name).setPath(path).setUrl(url)
                .setType(type).setSize((long) content.length);
        fileMapper.insert(file);
        return file;
    }

    @VisibleForTesting
    String generateUploadPath(String name, String directory) {
        // 1.1 处理 name 和 directory 的合法性
        name = FilePathUtils.validateFileName(name);
        FilePathUtils.validatePath(name);
        FilePathUtils.validateDirectory(directory);
        // 1.2 生成前缀、后缀
        String prefix = null;
        if (PATH_PREFIX_DATE_ENABLE) {
            prefix = LocalDateTimeUtil.format(LocalDateTimeUtil.now(), PURE_DATE_PATTERN);
        }
        String suffix = null;
        if (PATH_SUFFIX_TIMESTAMP_ENABLE) {
            // 5 位随机数，避免同一毫秒内的重复
            suffix = String.valueOf(System.currentTimeMillis()) + RandomUtil.randomInt(10000, 100000);
        }

        // 2.1 先拼接 suffix 后缀
        if (StrUtil.isNotEmpty(suffix)) {
            if (PATH_SUFFIX_AS_DIRECTORY) {
                name = suffix + StrUtil.SLASH + name;
            } else {
                String ext = FileUtil.extName(name);
                if (StrUtil.isNotEmpty(ext)) {
                    name = FileUtil.mainName(name) + StrUtil.C_UNDERLINE + suffix + StrUtil.DOT + ext;
                } else {
                    name = name + StrUtil.C_UNDERLINE + suffix;
                }
            }
        }
        // 2.2 再拼接 prefix 前缀
        if (StrUtil.isNotEmpty(prefix)) {
            name = prefix + StrUtil.SLASH + name;
        }
        // 2.3 最后拼接 directory 目录
        if (StrUtil.isNotEmpty(directory)) {
            name = directory + StrUtil.SLASH + name;
        }
        return name;
    }

    @Override
    @SneakyThrows
    public FilePresignedUrlRespVO presignPutUrl(String name, String directory) {
        return presignPutUrl(name, directory, null);
    }

    @Override
    public FilePresignedUrlRespVO presignPutUrl(String name, String directory, String type) {
        return presignPutUrl(name, directory, type, FileUploadSceneEnum.GENERAL);
    }

    @Override
    public FilePresignedUrlRespVO presignPutUrl(String name, String directory, String type,
                                                FileUploadSceneEnum scene) {
        if (scene != null && scene != FileUploadSceneEnum.GENERAL) {
            throw exception(FILE_UPLOAD_SCENE_DIRECT_UPLOAD_NOT_SUPPORTED, scene.getValue());
        }
        // 1. 生成上传的 path，需要保证唯一
        String path = generateUploadPath(name, directory);

        // 2. 获取文件预签名地址
        FileClient fileClient = getPublicMasterFileClient();
        String uploadUrl = fileClient.presignPutUrl(path, type);
        String visitUrl = fileClient.presignGetUrl(path, null);
        return new FilePresignedUrlRespVO().setConfigId(fileClient.getId())
                .setPath(path).setUploadUrl(uploadUrl).setUrl(visitUrl)
                .setUploadHeaders(fileClient.getPresignPutHeaders(type));
    }

    @Override
    public String presignGetUrl(String url, Integer expirationSeconds) {
        FileClient fileClient = getPublicMasterFileClient();
        return fileClient.presignGetUrl(url, expirationSeconds);
    }

    private FileClient getPublicMasterFileClient() {
        FileClient client = fileConfigService.getMasterFileClient();
        if (client == null) {
            throw exception(FILE_PUBLIC_MASTER_NOT_EXISTS);
        }
        return client;
    }

    @Override
    public String presignGetUrl(Long fileId, Integer expirationSeconds) {
        FileDO file = validateFileExists(fileId);
        FileClient fileClient = fileConfigService.getFileClient(file.getConfigId());
        Assert.notNull(fileClient, "客户端({}) 不能为空", file.getConfigId());
        int effectiveExpirationSeconds = expirationSeconds != null
                ? expirationSeconds : PRIVATE_GET_URL_EXPIRATION_SECONDS;
        return fileClient.presignGetUrl(file.getUrl(), effectiveExpirationSeconds);
    }

    @Override
    public boolean isPrivatePresignedGetSupported() {
        FileClient fileClient = fileConfigService.getMasterFileClient();
        return fileClient != null && fileClient.isPrivatePresignedGetSupported();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isPrivateMasterSupported() {
        FileClient fileClient = fileConfigService.getPrivateMasterFileClientForShare();
        return fileClient != null && fileClient.isPrivatePresignedGetSupported();
    }

    @Override
    public Long createFile(FileCreateReqVO createReqVO) {
        FileUploadSceneEnum scene = createReqVO.getUploadScene();
        if (scene != null && scene != FileUploadSceneEnum.GENERAL) {
            throw exception(FILE_UPLOAD_SCENE_DIRECT_UPLOAD_NOT_SUPPORTED, scene.getValue());
        }
        // 1.1 校验参数的合法性
        FilePathUtils.validatePath(createReqVO.getPath());
        createReqVO.setName(FilePathUtils.validateFileName(createReqVO.getName()));
        // 1.2 处理 URL 的合法性，移除 URL 中的查询参数（例如签名参数），保证 URL 的唯一性
        createReqVO.setUrl(HttpUtils.removeUrlQuery(createReqVO.getUrl())); // 目的：移除私有桶情况下，URL 的签名参数

        // 2. 保存到数据库
        FileDO file = BeanUtils.toBean(createReqVO, FileDO.class);
        fileMapper.insert(file);
        return file.getId();
    }

    @Override
    public FileDO getFile(Long id) {
        return validateFileExists(id);
    }

    @Override
    public void deleteFile(Long id) throws Exception {
        // 1.1 校验存在
        FileDO file = validateFileExists(id);
        // 1.2 校验路径合法性，避免误删文件存储器中的其他文件
        FilePathUtils.validatePath(file.getPath());

        // 2.1 从文件存储器中删除
        FileClient client = fileConfigService.getFileClient(file.getConfigId());
        Assert.notNull(client, "客户端({}) 不能为空", file.getConfigId());
        client.delete(file.getPath());

        // 2.2 删除记录
        fileMapper.deleteById(id);
    }

    @Override
    @SneakyThrows
    public void deleteFileList(List<Long> ids) {
        // 删除文件
        List<FileDO> files = fileMapper.selectByIds(ids);
        for (FileDO file : files) {
            FilePathUtils.validatePath(file.getPath());
            // 获取客户端
            FileClient client = fileConfigService.getFileClient(file.getConfigId());
            Assert.notNull(client, "客户端({}) 不能为空", file.getPath());
            // 删除文件
            client.delete(file.getPath());
        }

        // 删除记录
        fileMapper.deleteByIds(ids);
    }

    private FileDO validateFileExists(Long id) {
        FileDO fileDO = fileMapper.selectById(id);
        if (fileDO == null) {
            throw exception(FILE_NOT_EXISTS);
        }
        return fileDO;
    }

    @Override
    public byte[] getFileContent(Long configId, String path) throws Exception {
        // 1. 校验路径合法性
        FilePathUtils.validatePath(path);

        // 2.1 获取客户端
        FileClient client = fileConfigService.getFileClient(configId);
        Assert.notNull(client, "客户端({}) 不能为空", configId);
        // 2.2 获取文件内容
        return client.getContent(path);
    }

    @Override
    public FileDO getFileByConfigIdAndPath(Long configId, String path) {
        return fileMapper.selectLatestByConfigIdAndPath(configId, path);
    }

    @Override
    @Transactional(readOnly = true)
    public FileDO getFileByUrl(String url) {
        if (StrUtil.isBlank(url)) {
            return null;
        }
        // 服务端上传可能保存完整签名 URL，直传登记则会移除查询参数。
        FileDO file = fileMapper.selectByUrl(url);
        if (file == null && url.indexOf('?') >= 0) {
            return fileMapper.selectByUrl(HttpUtils.removeUrlQuery(url));
        }
        return file;
    }

}
