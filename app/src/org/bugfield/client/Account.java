package org.bugfield.client;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/**
 * A server's account service, found through its dispatch ({@code /bugfield/launcher} names
 * the port) and always reached over HTTPS on the server's own host, so a changed answer from
 * the plain HTTP dispatch can send the password nowhere else. Redirects are never followed.
 * The certificate is checked against the public authorities, or, for a server on this device
 * or a private network only, against the kit's local certificate (Dev Mode), when it has one.
 *
 * <pre>
 *   /account/register {name, password} -> {uid, name, device}
 *   /account/login    {name, password} -> {uid, name, device}
 *   /account/play     {device}         -> {uid, name, token}   the game's login for one start
 *   /account/logout   {device}         -> {}
 *   /account/password {device, password, new_password}
 *                                      -> {uid, name, device}  every other login ended
 *   failures: {"error": code}
 * </pre>
 */
public final class Account {
    static final int TIMEOUT_MS = Fetch.TIMEOUT_MS;
    static final int MAX_REPLY = 64 * 1024;

    private final String base;
    private final SSLContext tls;

    private Account(String base, SSLContext tls) {
        this.base = base;
        this.tls = tls;
    }

    /** Whether the server answers, and its account service's port (0: it has none). */
    public static int servicePort(Address server) throws AccountError {
        String[] reply = plainGet(server, "/bugfield/launcher");
        int status = Integer.parseInt(reply[0]);
        if (status == 404) throw new AccountError(AccountError.Kind.NO_SERVICE, "");
        if (status != 200) throw new AccountError(AccountError.Kind.BAD_REPLY, "status " + status);
        try {
            Map<String, Object> info = JsonReader.object(reply[1]);
            Object port = info.get("account_port");
            if (port == null) return 0;
            if (!(port instanceof Double)) throw new AccountError(AccountError.Kind.BAD_REPLY, "account port");
            double p = (Double) port;
            if (p != Math.rint(p) || p < 1 || p > 65535) throw new AccountError(AccountError.Kind.BAD_REPLY, "account port " + p);
            return (int) p;
        } catch (IllegalArgumentException e) {
            throw new AccountError(AccountError.Kind.BAD_REPLY, e.getMessage());
        }
    }

    /**
     * A plain HTTP GET to the dispatch ({@link Fetch#plain}). Returns {status, body}; the body
     * must come with a Content-Length (as the dispatch sends it), redirects are answers like any
     * other.
     */
    static String[] plainGet(Address server, String path) throws AccountError {
        try (Fetch.Answer a = Fetch.plain(server.host, server.port, path)) {
            return new String[] {String.valueOf(a.status), new String(Fetch.body(a, MAX_REPLY), StandardCharsets.UTF_8)};
        } catch (Fetch.BadReply e) {
            throw new AccountError(AccountError.Kind.BAD_REPLY, e.getMessage());
        } catch (IOException e) {
            throw new AccountError(AccountError.Kind.UNREACHABLE, String.valueOf(e.getMessage()));
        }
    }

    /**
    * The service of {@code server}. {@code localCa} is the kit's local certificate (PEM), used
    * only when the server is local ({@link Address#isLocal}); with null, the public authorities
    * are used.
    */
    public static Account of(Address server, byte[] localCa) throws AccountError {
        int port = servicePort(server);
        if (port == 0) throw new AccountError(AccountError.Kind.NO_SERVICE, "");
        return at("https://" + server.host + ":" + port, server.isLocal() ? localCa : null);
    }

    /** The service at {@code base} ({@code https://host:port}), {@code ca} as for {@link #of}. */
    public static Account at(String base, byte[] ca) throws AccountError {
        try {
            return new Account(base, trusting(ca));
        } catch (GeneralSecurityException | IOException e) {
            throw new AccountError(AccountError.Kind.BAD_REPLY, "local certificate: " + e.getMessage());
        }
    }

    /** What HTTPS trusts: only the certificate {@code ca} (PEM), or the public authorities when
     *  null (then null too). */
    static SSLContext trusting(byte[] ca) throws GeneralSecurityException, IOException {
        if (ca == null) return null;
        CertificateFactory f = CertificateFactory.getInstance("X.509");
        Certificate cert = f.generateCertificate(new java.io.ByteArrayInputStream(ca));
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        ks.setCertificateEntry("local", cert);
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, tmf.getTrustManagers(), null);
        return ctx;
    }

    public Login register(String name, String password) throws AccountError {
        return loginLike("register", name, password);
    }

    public Login login(String name, String password) throws AccountError {
        return loginLike("login", name, password);
    }

    /** The game's login for one start. */
    public Session play(Login login) throws AccountError {
        Map<String, Object> r = post("play", "{\"device\":" + Json.quote(login.device) + "}");
        return new Session(text(r, "uid"), text(r, "name"), text(r, "token"));
    }

    /** Ends this app's login on the server (the device token stops working). */
    public void logout(Login login) throws AccountError {
        post("logout", "{\"device\":" + Json.quote(login.device) + "}");
    }

    /**
     * Changes the account's password, {@code password} being the current one. Returns this
     * app's new login, to keep in place of {@code login}: the old device no longer works, nor
     * does any other login to the account.
     */
    public Login changePassword(Login login, String password, String newPassword) throws AccountError {
        return readLogin(post("password", "{\"device\":" + Json.quote(login.device)
                + ",\"password\":" + Json.quote(password)
                + ",\"new_password\":" + Json.quote(newPassword) + "}"));
    }

    private Login loginLike(String path, String name, String password) throws AccountError {
        return readLogin(post(path, "{\"name\":" + Json.quote(name) + ",\"password\":" + Json.quote(password) + "}"));
    }

    private static Login readLogin(Map<String, Object> r) throws AccountError {
        return new Login(text(r, "uid"), text(r, "name"), text(r, "device"));
    }

    /** A uid may come as a number or a string; every other field is a non-empty string. */
    private static String text(Map<String, Object> r, String key) throws AccountError {
        Object v = r.get(key);
        if (v instanceof Double && key.equals("uid")) {
            double d = (Double) v;
            if (d == Math.rint(d) && d > 0) return String.valueOf((long) d);
        }
        if (v instanceof String && !((String) v).isEmpty()) return (String) v;
        throw new AccountError(AccountError.Kind.BAD_REPLY, "no " + key);
    }

    private Map<String, Object> post(String path, String body) throws AccountError {
        HttpsURLConnection c;
        try {
            c = (HttpsURLConnection) java.net.URI.create(base + "/account/" + path).toURL().openConnection();
        } catch (IOException | ClassCastException | IllegalArgumentException e) {
            throw new AccountError(AccountError.Kind.UNREACHABLE, String.valueOf(e.getMessage()));
        }
        if (tls != null) c.setSSLSocketFactory(tls.getSocketFactory());
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        try {
            try (OutputStream out = c.getOutputStream()) {
                out.write(bytes);
            }
            int status = c.getResponseCode();
            InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream();
            String text = in == null ? "" : read(in);
            if (status >= 300 && status < 400) throw new AccountError(AccountError.Kind.BAD_REPLY, "redirect " + status);
            Map<String, Object> r;
            try {
                r = JsonReader.object(text);
            } catch (IllegalArgumentException e) {
                throw new AccountError(AccountError.Kind.BAD_REPLY, "status " + status);
            }
            Object error = r.get("error");
            if (error instanceof String) throw new AccountError(AccountError.Kind.REFUSED, (String) error);
            if (status != 200) throw new AccountError(AccountError.Kind.BAD_REPLY, "status " + status);
            return r;
        } catch (IOException e) {
            throw new AccountError(AccountError.Kind.UNREACHABLE, String.valueOf(e.getMessage()));
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = s.read(buf)) >= 0) {
                if (out.size() + n > MAX_REPLY) throw new IOException("answer too long");
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
