package com.abt.sys.controller;

import com.abt.common.model.R;
import com.abt.common.util.FileUtil;
import com.abt.common.util.MessageUtil;
import com.abt.common.util.TokenUtil;
import com.abt.sys.exception.BusinessException;
import com.abt.sys.model.dto.UserView;
import com.abt.sys.model.entity.SystemFile;
import com.abt.sys.service.IFileService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.support.MessageSourceAccessor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 *
 */
@RestController
@Slf4j
@RequestMapping("/sys/file")
public class FileController {

    protected MessageSourceAccessor messages = MessageUtil.getAccessor();

    @Value("${com.abt.file.upload.save}")
    private String savedRoot;

    @Value("${com.abt.file.upload.temp}")
    private String tempAccess;

    /**
     * IIS网站附件根目录
     */
    @Value("${com.abt.file.iis.root}")
    private String iisRoot;

//    @Value("${com.abt.file.web.root}")
    private static final String tempRoot = "E:\\质检OA附件记录";

    private final IFileService fileService;



    public FileController(IFileService fileService) {
        this.fileService = fileService;
    }

    /**
     * 上传文件，但不保存文件信息到数据库。仅上传目录
     * @param files 上传的文件
     * @param service 文件所属服务
     */
    @PostMapping("/upload")
    public R<List<SystemFile>> upload(@RequestParam("file") MultipartFile[] files
            , @RequestParam("service") String service, @RequestParam(value = "withTime", required = false, defaultValue = "true") Boolean withTime) {
        UserView user = TokenUtil.getUserFromAuthToken();
        if (files == null || files.length < 1) {
            log.warn("用户没有上传文件");
            return R.noFileUpload();
        }
        String failed = null;
        String msg = null;
        List<SystemFile> saved = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file.isEmpty()) {
                continue;
            }
            try {
                SystemFile systemFile = fileService.saveFile(file, savedRoot, service, true, withTime);
                saved.add(systemFile);
            } catch (Exception e) {
                log.error("保存文件失败", e);
                if (failed != null) {
                    failed = " ," + failed + file.getOriginalFilename();
                } else {
                    failed = file.getName();
                }
                msg = MessageUtil.format("com.abt.sys.FileController.save.error", failed);
            }
        }
        return R.success(saved, saved.size(), msg);
    }

    /**
     * 删除单个文件
     * @param fullUrl 文件完整地址
     */
    @GetMapping("/del")
    public R<Object> delete(@RequestParam String fullUrl) {
        log.info("=== 删除文件！fullUrl: {}", fullUrl);
        final boolean delete = fileService.delete(fullUrl);
        if (delete) {
            return R.success();
        } else {
            log.error("删除文件失败! {}", fullUrl);
            throw new BusinessException("删除文件失败!");
//            return R.fail("删除文件失败 - " + fullUrl);
        }
    }


    /**
     * 删除多个为念
     * @param urlList 文件完整地址集合
     */
    public R deleteAll(@RequestParam String[] urlList) {
        StringBuilder msg = new StringBuilder();
        for (String url : urlList) {
            final boolean delete = fileService.delete(url);
            if (!delete) {
                msg.append(url).append(" 删除失败");
            }
        }
        if (msg.isEmpty()) {
            return R.success("删除文件成功");
        }
        return R.success(msg);
    }

    @GetMapping("/download")
    public ResponseEntity<Resource> download(@RequestParam String url, @RequestParam String name) {
        FileSystemResource file = new FileSystemResource(new File(url));
        if (!file.isReadable()) {
            return ResponseEntity.status(HttpStatus.EXPECTATION_FAILED).build();
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentDisposition(ContentDisposition.attachment().filename(name, StandardCharsets.UTF_8).build());
        headers.setContentType(MediaTypeFactory.getMediaType(name).orElse(MediaType.APPLICATION_OCTET_STREAM));
        headers.set("X-Content-Type-Options", "nosniff");
        return new ResponseEntity<>(file, headers, HttpStatus.OK);
    }

    /**
     * 复制文件到外网可访问的地址
     * todo: 需要定时清理临时文件
     * @param url 文件原始地址
     */
    @GetMapping("/copy/temp")
    public R<String> copyToTempFile(String url, String originalName) throws IOException {
        File file = new File(url);
        String rename = FileUtil.rename(originalName);
        String path = tempRoot + File.separator + tempAccess;
        File dir = new File(path);
        if (!FileUtils.isDirectory(dir)) {
            dir.mkdirs();
        }
        String newUrl = path + File.separator + rename;
        File tempFile = new File(newUrl);
        //复制文件到外网临时地址
        FileUtils.copyFile(file, tempFile);
        return R.success(tempAccess + File.separator + rename, "获取新的url");
    }

    /**
     * 上传至IIS附件文件夹iisRoot，文件实际路径为iisRoot+path+文件名。返回文件的完整URL。文件保存要防止重名，返回SystemFile记录真实的文件名
     * 单文件上传
     * @param file 上传的文件
     * @param path 子文件夹路径
     * @return R<SystemFile>
     */
    @PostMapping("/upload/iis")
    public R<SystemFile> uploadIIS(@RequestParam("file") MultipartFile file, String path) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("未上传文件");
        }
        String subPath = path == null ? "" : path.trim();
        if (subPath.contains("..")) {
            throw new BusinessException("非法路径参数");
        }
        subPath = subPath.replace("/", File.separator).replace("\\", File.separator);
        while (subPath.startsWith(File.separator)) {
            subPath = subPath.substring(1);
        }
        String saveDir = iisRoot;
        if (!subPath.isEmpty()) {
            saveDir = iisRoot + File.separator + subPath;
        }
        final String newName = FileUtil.saveFile(file, saveDir, true);
        SystemFile systemFile = new SystemFile();
        systemFile.setId(UUID.randomUUID().toString());
        systemFile.setOriginalName(file.getOriginalFilename());
        systemFile.setName(newName);
        systemFile.setService(path);
        systemFile.setUrl(subPath + File.separator + newName);
        systemFile.setFullPath(new File(saveDir, newName).getAbsolutePath());
        systemFile.setType(FileUtil.getFileExtension(newName));
        return R.success(systemFile, "上传成功");
    }


}
