package com.courseshare.app;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import fi.iki.elonen.NanoHTTPD;

public class LocalProxyServer extends NanoHTTPD {
    private static final String TAG = "LocalProxyServer";
    public static final String DEFAULT_BACKEND_URL = "https://116.62.225.224";

    private final Context context;
    private static SSLSocketFactory sslSocketFactory = null;

    static {
        try {
            TrustManager[] trustAllCerts = new TrustManager[]{
                new X509TrustManager() {
                    public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                    public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                    public void checkServerTrusted(X509Certificate[] certs, String authType) {}
                }
            };
            SSLContext sc = SSLContext.getInstance("TLS");
            sc.init(null, trustAllCerts, new java.security.SecureRandom());
            sslSocketFactory = sc.getSocketFactory();
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize SSLContext", e);
        }
    }

    public LocalProxyServer(Context context, int port) {
        super("127.0.0.1", port);
        this.context = context.getApplicationContext();
    }

    public String getBackendUrl() {
        return DEFAULT_BACKEND_URL;
    }

    @Override
    public Response serve(IHTTPSession session) {
        Method method = session.getMethod();
        String uri = session.getUri();

        // 1. Handle CORS Preflight (OPTIONS)
        if (Method.OPTIONS.equals(method)) {
            Response response = newFixedLengthResponse(Response.Status.OK, "text/plain", "");
            addCorsHeaders(response);
            return response;
        }

        // 2. Handle Static H5 Assets
        if (uri.equals("/") || uri.startsWith("/h5/")) {
            return serveAsset(uri);
        }

        // 3. Handle Backend API / Uploads Proxy
        if (uri.startsWith("/api/") || uri.startsWith("/uploads/")) {
            return proxyBackend(session);
        }

        // 4. Default fallback: redirect to /h5/index.html
        Response redirect = newFixedLengthResponse(Response.Status.REDIRECT, "text/plain", "Redirecting to /h5/index.html");
        redirect.addHeader("Location", "/h5/index.html");
        return redirect;
    }

    private Response serveAsset(String uri) {
        if (uri.equals("/") || uri.equals("/h5/")) {
            uri = "/h5/index.html";
        }
        String assetPath = uri.startsWith("/") ? uri.substring(1) : uri;
        try {
            InputStream is = context.getAssets().open(assetPath);
            String mime = getMimeType(assetPath);
            Response response = newChunkedResponse(Response.Status.OK, mime, is);
            addCorsHeaders(response);
            return response;
        } catch (IOException e) {
            // SPA fallback
            if (uri.startsWith("/h5/") && !uri.contains(".")) {
                try {
                    InputStream is = context.getAssets().open("h5/index.html");
                    Response response = newChunkedResponse(Response.Status.OK, "text/html; charset=utf-8", is);
                    addCorsHeaders(response);
                    return response;
                } catch (IOException ignored) {}
            }
            Response notFound = newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Asset not found: " + assetPath);
            addCorsHeaders(notFound);
            return notFound;
        }
    }

    private Response proxyBackend(IHTTPSession session) {
        String backend = getBackendUrl();
        String targetUrl = backend + session.getUri();
        String query = session.getQueryParameterString();
        if (query != null && !query.isEmpty()) {
            targetUrl += "?" + query;
        }

        HttpURLConnection conn = null;
        try {
            URL url = new URL(targetUrl);
            conn = (HttpURLConnection) url.openConnection();

            if (conn instanceof HttpsURLConnection) {
                HttpsURLConnection httpsConn = (HttpsURLConnection) conn;
                if (sslSocketFactory != null) {
                    httpsConn.setSSLSocketFactory(sslSocketFactory);
                }
                httpsConn.setHostnameVerifier((hostname, sslSession) -> true);
            }

            conn.setRequestMethod(session.getMethod().name());
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(120000); // 120s for AI streaming
            conn.setInstanceFollowRedirects(false);

            // Forward incoming headers
            Map<String, String> headers = session.getHeaders();
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                String key = entry.getKey();
                String value = entry.getValue();
                if (key == null || value == null) continue;
                if (key.equalsIgnoreCase("host") || key.equalsIgnoreCase("content-length")) {
                    continue;
                }
                conn.setRequestProperty(key, value);
            }

            // Forward request body if present
            int contentLength = 0;
            String clStr = headers.get("content-length");
            if (clStr != null) {
                try {
                    contentLength = Integer.parseInt(clStr);
                } catch (NumberFormatException ignored) {}
            }

            Method method = session.getMethod();
            if (contentLength > 0 && (Method.POST.equals(method) || Method.PUT.equals(method) || Method.PATCH.equals(method))) {
                conn.setDoOutput(true);
                OutputStream out = conn.getOutputStream();
                InputStream in = session.getInputStream();
                byte[] buf = new byte[8192];
                int remaining = contentLength;
                while (remaining > 0) {
                    int r = in.read(buf, 0, Math.min(buf.length, remaining));
                    if (r == -1) break;
                    out.write(buf, 0, r);
                    remaining -= r;
                }
                out.flush();
            }

            // Get response
            int status = conn.getResponseCode();
            InputStream respStream = (status >= 200 && status < 400) ? conn.getInputStream() : conn.getErrorStream();
            if (respStream == null) {
                respStream = new ByteArrayInputStream(new byte[0]);
            }

            String contentType = conn.getContentType();
            if (contentType == null) contentType = "application/json; charset=utf-8";

            Response.IStatus responseStatus = Response.Status.lookup(status);
            if (responseStatus == null) {
                responseStatus = new CustomStatus(status);
            }

            Response response = newChunkedResponse(responseStatus, contentType, respStream);

            // Forward response headers
            for (Map.Entry<String, List<String>> header : conn.getHeaderFields().entrySet()) {
                String key = header.getKey();
                if (key != null && !key.equalsIgnoreCase("Transfer-Encoding") && !key.equalsIgnoreCase("Content-Length")) {
                    response.addHeader(key, header.getValue().get(0));
                }
            }
            addCorsHeaders(response);
            return response;

        } catch (Exception e) {
            Log.e(TAG, "Proxy error connecting to " + targetUrl, e);
            return makeJsonError("连接服务器失败 [" + backend + "]: " + e.getMessage());
        }
    }

    private Response makeJsonError(String message) {
        String json = "{\"code\":-1,\"message\":\"" + escapeJson(message) + "\",\"data\":null}";
        Response res = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", json);
        addCorsHeaders(res);
        return res;
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    private void addCorsHeaders(Response response) {
        response.addHeader("Access-Control-Allow-Origin", "*");
        response.addHeader("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, PATCH, OPTIONS");
        response.addHeader("Access-Control-Allow-Headers", "*");
        response.addHeader("Access-Control-Max-Age", "86400");
    }

    private String getMimeType(String path) {
        int dot = path.lastIndexOf('.');
        if (dot < 0) return "application/octet-stream";
        String ext = path.substring(dot + 1).toLowerCase();
        switch (ext) {
            case "html": case "htm": return "text/html; charset=utf-8";
            case "js": case "mjs": return "application/javascript; charset=utf-8";
            case "css": return "text/css; charset=utf-8";
            case "json": return "application/json; charset=utf-8";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "gif": return "image/gif";
            case "svg": return "image/svg+xml";
            case "ico": return "image/x-icon";
            case "woff": return "font/woff";
            case "woff2": return "font/woff2";
            case "ttf": return "font/ttf";
            case "mp3": return "audio/mpeg";
            case "pdf": return "application/pdf";
            default: return "application/octet-stream";
        }
    }

    private static class CustomStatus implements Response.IStatus {
        private final int code;
        public CustomStatus(int code) { this.code = code; }
        @Override public String getDescription() { return "" + code + " Status"; }
        @Override public int getRequestStatus() { return code; }
    }
}