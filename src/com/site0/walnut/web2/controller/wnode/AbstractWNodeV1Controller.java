package com.site0.walnut.web2.controller.wnode;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import org.nutz.lang.util.NutMap;
import org.nutz.web.WebException;

import com.site0.walnut.api.err.Er;
import com.site0.walnut.ext.sys.wnode.WNodeNames;
import com.site0.walnut.mvc.AbstractWnController;
import com.site0.walnut.mvc.WnMvcContext;
import com.site0.walnut.mvc.WnMvcRequest;
import com.site0.walnut.mvc.WnMvcView;
import com.site0.walnut.util.WnConfig;
import com.site0.walnut.util.Ws;

/**
 * 本机 {@code /wnode/v1/*} 控制器的公共入口：先检查配置、来源与令牌，再交给具体的 V1 接口。
 *
 * <p>
 * 令牌文件每次请求重新读取。来源比较的是 TCP 对端地址（不走 {@code X-Forwarded-For}），
 * {@code localhost} 按 IPv4 / IPv6 回环地址处理。鉴权失败一律返回 AjaxReturn 失败信封。
 * </p>
 */
public abstract class AbstractWNodeV1Controller extends AbstractWnController {

    private static final String DEFAULT_TOKEN_FILE = "/etc/wnode.token";

    private static final String DEFAULT_ALLOW_IPS = "127.0.0.1,localhost,::1";

    @Override
    public WnMvcView handle(WnMvcContext ctx) {
        try {
            this.checkAccess(ctx);
            return this.handleV1(ctx);
        }
        catch (RuntimeException e) {
            return this.failure(e);
        }
    }

    /**
     * 已通过配置、来源与令牌检查后执行具体接口。
     */
    protected abstract WnMvcView handleV1(WnMvcContext ctx);

    protected WnMvcView failure(RuntimeException e) {
        WebException we = Er.wrap(e);
        String code = we.getKey();
        if (Ws.isBlank(code)) {
            code = "e.wnode.internal";
        }
        String msg = we.getReasonString();
        if (Ws.isBlank(msg)) {
            msg = e.getMessage();
        }
        if (Ws.isBlank(msg)) {
            msg = e.getClass().getName();
        }
        return WnMvcView.ajax(code, msg);
    }

    private void checkAccess(WnMvcContext ctx) {
        WnConfig conf = conf(ctx);
        if (null == conf) {
            throw this.configInvalid("missing config");
        }
        if (!this.isEnabled(conf)) {
            throw Er.create("e.wnode.config.disabled");
        }

        Set<InetAddress> allowed = this.loadAllowedAddresses(conf);
        String peer = peerAddress(ctx.request());
        if (!isAllowed(peer, allowed)) {
            throw Er.create("e.wnode.auth.not_allowed", peer);
        }

        String expected = this.readToken(conf);
        String provided = bearerToken(ctx.request().getHeader("Authorization"));
        if (null == provided) {
            throw Er.create("e.wnode.auth.missing_token");
        }
        if (!MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8),
                                   expected.getBytes(StandardCharsets.UTF_8))) {
            throw Er.create("e.wnode.auth.invalid_token");
        }
    }

    private boolean isEnabled(WnConfig conf) {
        String raw = conf.get("wnode-enabled");
        if (null == raw) {
            return true;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(value) || "1".equals(value) || "yes".equals(value)
            || "on".equals(value)) {
            return true;
        }
        if ("false".equals(value) || "0".equals(value) || "no".equals(value)
            || "off".equals(value)) {
            return false;
        }
        throw this.configInvalid("wnode-enabled=" + raw);
    }

    private Set<InetAddress> loadAllowedAddresses(WnConfig conf) {
        String raw = conf.get("wnode-allow-ips");
        if (null == raw) {
            raw = DEFAULT_ALLOW_IPS;
        }
        Set<InetAddress> allowed = new HashSet<>();
        boolean hasAny = false;
        for (String item : raw.split(",", -1)) {
            String text = item.trim();
            if (Ws.isBlank(text)) {
                continue;
            }
            hasAny = true;
            if ("localhost".equalsIgnoreCase(text)) {
                addLoopback(allowed);
                continue;
            }
            InetAddress addr = parseIp(text);
            if (null == addr) {
                throw this.configInvalid("wnode-allow-ips=" + raw);
            }
            allowed.add(addr);
        }
        if (!hasAny) {
            throw this.configInvalid("wnode-allow-ips is empty");
        }
        return allowed;
    }

    private String readToken(WnConfig conf) {
        String rawPath = conf.get("wnode-token-file");
        String pathText = null == rawPath ? DEFAULT_TOKEN_FILE : rawPath.trim();
        if (Ws.isBlank(pathText)) {
            throw this.configInvalid("wnode-token-file is empty");
        }
        Path path;
        try {
            path = Paths.get(pathText);
        }
        catch (RuntimeException e) {
            throw this.configInvalid("invalid wnode-token-file: " + pathText);
        }
        if (!Files.isRegularFile(path)) {
            throw this.configInvalid("token file not found: " + pathText);
        }
        try {
            checkTokenFilePermissions(path);
            byte[] bytes = Files.readAllBytes(path);
            String raw = new String(bytes, StandardCharsets.UTF_8);
            String token = raw.trim();
            if (Ws.isBlank(token) || token.indexOf('\n') >= 0 || token.indexOf('\r') >= 0) {
                throw this.configInvalid("invalid token file: " + pathText);
            }
            for (int i = 0; i < token.length(); i++) {
                char c = token.charAt(i);
                if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                    throw this.configInvalid("invalid token file: " + pathText);
                }
            }
            return token;
        }
        catch (IOException e) {
            throw this.configInvalid("cannot read token file: " + pathText);
        }
    }

    private static void checkTokenFilePermissions(Path path) throws IOException {
        try {
            PosixFileAttributeView view = Files.getFileAttributeView(path,
                                                                     PosixFileAttributeView.class);
            if (null == view) {
                return;
            }
            for (PosixFilePermission p : Files.getPosixFilePermissions(path)) {
                if (p != PosixFilePermission.OWNER_READ
                    && p != PosixFilePermission.OWNER_WRITE) {
                    throw new IOException("token file permissions are too open");
                }
            }
        }
        catch (UnsupportedOperationException e) {
            // 非 POSIX 文件系统不支持权限检查
        }
    }

    private static String bearerToken(String authorization) {
        if (Ws.isBlank(authorization)) {
            return null;
        }
        String text = authorization.trim();
        if (text.length() <= 7
            || !text.regionMatches(true, 0, "Bearer", 0, 6)
            || !Character.isWhitespace(text.charAt(6))) {
            return null;
        }
        String token = text.substring(6).trim();
        return token.isEmpty() ? null : token;
    }

    private static String peerAddress(WnMvcRequest req) {
        String host = req.getRemoteHost();
        String addr = req.getRemoteAddr();
        if (parseIp(host) != null) {
            return host.trim();
        }
        // Mock/部分容器 getRemoteHost 返回主机名；有 IP 形态的地址时用地址，避免 DNS 与反代头影响
        if (parseIp(addr) != null) {
            return addr.trim();
        }
        if (!Ws.isBlank(host)) {
            return host.trim();
        }
        return null == addr ? null : addr.trim();
    }

    private static boolean isAllowed(String peer, Set<InetAddress> allowed) {
        if (Ws.isBlank(peer)) {
            return false;
        }
        String text = peer.trim();
        if ("localhost".equalsIgnoreCase(text)) {
            return allowed.contains(loopback4()) || allowed.contains(loopback6());
        }
        InetAddress addr = parseIp(text);
        return null != addr && allowed.contains(addr);
    }

    private static InetAddress parseIp(String text) {
        if (Ws.isBlank(text)) {
            return null;
        }
        String value = text.trim();
        if (value.startsWith("[") && value.endsWith("]") && value.length() > 2) {
            value = value.substring(1, value.length() - 1);
        }
        if (value.indexOf(':') < 0 && !value.matches("^\\d{1,3}(\\.\\d{1,3}){3}$")) {
            return null;
        }
        try {
            return InetAddress.getByName(value);
        }
        catch (Exception e) {
            return null;
        }
    }

    private static void addLoopback(Set<InetAddress> allowed) {
        allowed.add(loopback4());
        allowed.add(loopback6());
    }

    private static InetAddress loopback4() {
        try {
            return InetAddress.getByName("127.0.0.1");
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static InetAddress loopback6() {
        try {
            return InetAddress.getByName("::1");
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private WebException configInvalid(String reason) {
        return Er.create("e.wnode.config.invalid", reason);
    }

    protected String paramString(NutMap params, String key, String errCode) {
        Object value = params.get(key);
        if (value instanceof String[]) {
            String[] arr = (String[]) value;
            if (arr.length > 1) {
                throw Er.create(errCode, "duplicate " + key);
            }
            value = arr.length == 0 ? null : arr[0];
        }
        return null == value ? null : value.toString();
    }

    protected String singleDomain(NutMap params, String errCode) {
        String domain = paramString(params, "domain", errCode);
        domain = WNodeNames.checkDomain(domain, errCode);
        if (domain.indexOf(',') >= 0) {
            throw Er.create(errCode, domain);
        }
        return domain;
    }

    protected boolean paramBool(NutMap params, String key, String errCode) {
        String text = paramString(params, key, errCode);
        if (Ws.isBlank(text)) {
            return false;
        }
        String value = text.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(value) || "1".equals(value) || "yes".equals(value) || "on".equals(value)) {
            return true;
        }
        if ("false".equals(value) || "0".equals(value) || "no".equals(value)
            || "off".equals(value)) {
            return false;
        }
        throw Er.create(errCode, "invalid boolean: " + key + "=" + text);
    }

}
