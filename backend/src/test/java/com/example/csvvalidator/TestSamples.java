package com.example.csvvalidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 定位仓库根目录下 samples/ 中的测试数据文件。
 * 同时兼容在仓库根目录和 backend/ 目录下执行 mvn test。
 */
public final class TestSamples {

    private TestSamples() {
    }

    public static Path path(String name) {
        Path fromRoot = Paths.get("samples", name);
        if (Files.exists(fromRoot)) {
            return fromRoot;
        }
        Path fromBackend = Paths.get("..", "samples", name);
        if (Files.exists(fromBackend)) {
            return fromBackend;
        }
        throw new IllegalStateException("找不到测试数据文件 samples/" + name + "，当前工作目录: " + Paths.get("").toAbsolutePath());
    }

    public static byte[] bytes(String name) throws IOException {
        return Files.readAllBytes(path(name));
    }

    public static String text(String name) throws IOException {
        return new String(bytes(name), java.nio.charset.StandardCharsets.UTF_8);
    }
}
