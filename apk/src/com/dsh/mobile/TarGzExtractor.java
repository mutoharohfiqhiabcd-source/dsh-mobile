package com.dsh.mobile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.zip.GZIPInputStream;
import java.util.Map;

/**
 * 手写 tar.gz 解析器（不依赖 commons-compress，d8 可安全处理）。
 *
 * 支持的 tar 特性（rootfs 实际用到的）：
 * - 普通文件 / 目录 / 符号链接 / 硬链接
 * - ustar prefix 字段（>100 字符的路径）
 * - GNU longname ('L') / longlink ('K')
 * - PAX 扩展头 ('x' / 'g')：跳过
 * - 设备节点 / FIFO 等：跳过
 *
 * 权限处理与旧版一致：0o111 → 可执行；无写位 → 只读。
 */
public final class TarGzExtractor {
    private static final int BLOCK = 512;

    public interface Sink {
        void onEntry(long count, String name);
    }

    private TarGzExtractor() {
    }

    /**
     * 解压 tar.gz 到 dest（自动识别 gzip；调用方传原始 .tar.gz 流即可）。
     *
     * @return 条目总数
     */
    public static long extract(InputStream raw, File dest, Sink sink) throws IOException {
        if (!dest.exists() && !dest.mkdirs() && !dest.isDirectory()) {
            throw new IOException("无法创建目标目录: " + dest);
        }
        // 自动识别 gzip：.tar.gz 需要先解压
        PushbackInputStream probe = new PushbackInputStream(raw, 2);
        byte[] magic = new byte[2];
        int gotMagic = readFully(probe, magic, 2);
        if (gotMagic > 0) {
            probe.unread(magic, 0, gotMagic);
        }
        InputStream in = probe;
        if (gotMagic == 2 && (magic[0] & 0xFF) == 0x1F && (magic[1] & 0xFF) == 0x8B) {
            in = new GZIPInputStream(probe, 65536);
        }

        long count = 0;
        byte[] header = new byte[BLOCK];
        String pendingName = null;
        String pendingLink = null;

        while (true) {
            int got = readFully(in, header, BLOCK);
            if (got < BLOCK) {
                break;
            }
            if (isZeroBlock(header)) {
                break;
            }

            String name = cstr(header, 0, 100);
            long mode = parseNumeric(header, 100, 8);
            long size = parseNumeric(header, 124, 12);
            int typeflag = header[156] & 0xFF;
            String linkname = cstr(header, 157, 100);
            String prefix = cstr(header, 345, 155);
            if (prefix.length() > 0) {
                name = prefix + "/" + name;
            }
            if (pendingName != null) {
                name = pendingName;
                pendingName = null;
            }
            if (pendingLink != null) {
                linkname = pendingLink;
                pendingLink = null;
            }

            char type = (char) typeflag;
            if (type == 'L') {
                pendingName = readDataString(in, size);
                continue;
            }
            if (type == 'K') {
                pendingLink = readDataString(in, size);
                continue;
            }
            if (type == 'x' || type == 'g') {
                // PAX 扩展头：本项目打包的 rootfs 不含，直接跳过
                skip(in, size + padding(size));
                continue;
            }

            File target = resolve(dest, name);
            if (target == null) {
                // 非法路径（穿越/为空）：跳过数据
                skip(in, size + padding(size));
                continue;
            }

            try {
                if (type == '0' || type == '\0') {
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("无法创建目录: " + parent);
                    }
                    removeExisting(target);
                    FileOutputStream fo = new FileOutputStream(target);
                    try {
                        copyN(in, fo, size);
                    } finally {
                        fo.close();
                    }
                    skip(in, padding(size));
                    applyMode(target, (int) mode);
                } else if (type == '5') {
                    if (!target.exists() && !target.mkdirs() && !target.isDirectory()) {
                        throw new IOException("无法创建目录: " + target);
                    }
                    applyMode(target, (int) mode);
                } else if (type == '2') {
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("无法创建目录: " + parent);
                    }
                    removeExisting(target);
                    try {
                        Files.createSymbolicLink(target.toPath(), Paths.get(linkname));
                    } catch (Exception e) {
                        // 旧版行为：符号链接失败不中断整体解压
                    }
                } else if (type == '1') {
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("无法创建目录: " + parent);
                    }
                    File linkTarget = resolve(dest, linkname);
                    removeExisting(target);
                    boolean linked = false;
                    if (linkTarget != null && linkTarget.exists()) {
                        try {
                            Files.createLink(target.toPath(), linkTarget.toPath());
                            linked = true;
                        } catch (Exception ignored) {
                        }
                        if (!linked) {
                            // 退化为复制内容
                            try (InputStream src = Files.newInputStream(linkTarget.toPath());
                                 FileOutputStream fo = new FileOutputStream(target)) {
                                byte[] buf = new byte[65536];
                                int n;
                                while ((n = src.read(buf)) > 0) {
                                    fo.write(buf, 0, n);
                                }
                            }
                        }
                    }
                    applyMode(target, (int) mode);
                } else {
                    // 设备节点 / FIFO 等：跳过
                    skip(in, size + padding(size));
                    continue;
                }
            } catch (IOException e) {
                // 数据流级别的错误（读取/磁盘）：无法恢复，直接中止
                throw e;
            } catch (RuntimeException e) {
                // 单条目异常（如文件系统不支持的路径字符）：跳过该条目继续
                skip(in, size + padding(size));
                continue;
            }
            count++;
            if (sink != null) {
                sink.onEntry(count, name);
            }
        }
        return count;
    }

    /** 把 tar 内的相对路径解析到 dest 下，拒绝路径穿越。 */
    private static File resolve(File dest, String name) {
        String normalized = name;
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (normalized.isEmpty() || normalized.equals(".")) {
            return dest;
        }
        File cur = dest;
        for (String part : normalized.split("/")) {
            if (part.isEmpty() || part.equals(".")) {
                continue;
            }
            // 纯字符串校验：不允许 ".."，因此不可能逃出 dest
            if (part.equals("..")) {
                return null;
            }
            cur = new File(cur, part);
        }
        return cur;
    }

    /** 删除已存在的路径（文件/链接/非空目录）。 */
    private static void removeExisting(File file) {
        try {
            if (Files.isSymbolicLink(file.toPath())) {
                deleteQuietly(file);
                return;
            }
        } catch (RuntimeException ignored) {
            // 某些平台不支持该路径字符：退化为常规删除
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    removeExisting(child);
                }
            }
            deleteQuietly(file);
            return;
        }
        deleteQuietly(file);
    }

    private static void applyMode(File file, int mode) {
        if ((mode & 73) != 0) {
            file.setExecutable(true, false);
        }
        if ((mode & 146) == 0) {
            file.setReadOnly();
        }
    }

    private static void deleteQuietly(File file) {
        try {
            Files.deleteIfExists(file.toPath());
        } catch (Exception ignored) {
        }
    }

    private static int padding(long size) {
        int rem = (int) (size % BLOCK);
        return rem == 0 ? 0 : BLOCK - rem;
    }

    private static boolean isZeroBlock(byte[] block) {
        for (byte b : block) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    private static int readFully(InputStream in, byte[] buf, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = in.read(buf, off, len - off);
            if (n < 0) {
                return off;
            }
            off += n;
        }
        return off;
    }

    private static String cstr(byte[] buf, int off, int len) {
        int end = off;
        while (end < off + len && buf[end] != 0) {
            end++;
        }
        return new String(buf, off, end - off, StandardCharsets.UTF_8);
    }

    private static long parseNumeric(byte[] buf, int off, int len) {
        byte first = buf[off];
        if ((first & 128) != 0) {
            long value = first & 0x7F;
            for (int i = 1; i < len; i++) {
                value = (value << 8) | (buf[off + i] & 0xFF);
            }
            return value;
        }
        int end = off + len;
        int i = off;
        while (i < end && (buf[i] == ' ' || buf[i] == 0)) {
            i++;
        }
        long value = 0;
        while (i < end) {
            byte b = buf[i];
            if (b == 0 || b == ' ' || b < '0' || b > '7') {
                break;
            }
            value = value * 8 + (b - '0');
            i++;
        }
        return value;
    }

    private static byte[] readData(InputStream in, long size) throws IOException {
        if (size <= 0 || size > 8388608) {
            skip(in, size + padding(size));
            return new byte[0];
        }
        int len = (int) size;
        byte[] data = new byte[len];
        readFully(in, data, len);
        skip(in, padding(size));
        return data;
    }

    private static String readDataString(InputStream in, long size) throws IOException {
        byte[] data = readData(in, size);
        int end = 0;
        while (end < data.length && data[end] != 0) {
            end++;
        }
        return new String(data, 0, end, StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unused")
    private static void parsePax(byte[] data, Map<String, String> map) {
        int i = 0;
        while (i < data.length) {
            int space = i;
            while (space < data.length && data[space] != ' ') {
                space++;
            }
            if (space >= data.length) {
                return;
            }
            try {
                int len = Integer.parseInt(new String(data, i, space - i, StandardCharsets.US_ASCII));
                if (len <= 0 || i + len > data.length) {
                    return;
                }
                int end = i + len;
                String entry = new String(data, space + 1, (end - space) - 2, StandardCharsets.UTF_8);
                int eq = entry.indexOf('=');
                if (eq > 0) {
                    String key = entry.substring(0, eq);
                    if (key.equals("path") || key.equals("linkpath")) {
                        map.put(key, entry.substring(eq + 1));
                    }
                }
                i = end;
            } catch (NumberFormatException e) {
                return;
            }
        }
    }

    private static void skip(InputStream in, long size) throws IOException {
        long remaining = size;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    return;
                }
                skipped = 1;
            }
            remaining -= skipped;
        }
    }

    private static void copyN(InputStream in, FileOutputStream out, long size) throws IOException {
        byte[] buf = new byte[65536];
        long remaining = size;
        while (remaining > 0) {
            int want = (int) Math.min((long) buf.length, remaining);
            int n = in.read(buf, 0, want);
            if (n < 0) {
                throw new IOException("tar 数据提前结束，还差 " + remaining + " 字节");
            }
            out.write(buf, 0, n);
            remaining -= n;
        }
    }
}
