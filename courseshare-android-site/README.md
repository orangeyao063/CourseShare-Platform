# 课享 CourseShare · Android 下载站

站点文件在 `dist/`，可以直接放到静态服务器。安装包复用项目的 `CourseShare.apk`，网页上的版本号、支持的系统和 SHA-256 来自该文件。后续换包时，请一并更新两个下载链接、版本信息和 SHA-256。

本地预览：在当前目录执行 `node tools/preview.cjs`，打开 <http://127.0.0.1:8873/android/>。

## 部署到已有的 ECS

将 `courseshare-android-site.tar.gz` 通过阿里云 Workbench 上传到 `/root/`。发布包只包含 `android/`，部署到现有 Nginx 网站根目录的子路径，无需改配置或重启。控制台以 root 登录时执行：

```bash
test -d /var/www/admin && test ! -e /var/www/admin/android && +  (umask 022; tar --no-same-owner -xzf /root/courseshare-android-site.tar.gz -C /var/www/admin)
```

上线后访问 <https://116.62.225.224/android/>。验证页面和 APK：

```bash
curl -fsS https://116.62.225.224/android/ | grep -F '<title>课享 CourseShare · Android 下载</title>'
curl -fsS https://116.62.225.224/android/downloads/CourseShare-1.0.0.apk | sha256sum
```

预期 SHA-256：`95422a60f484011425d01db87b22a6bcdadeea1c84c411ef2787c2388632217a`。如果管理端之后整目录覆盖更新，须保留 `/var/www/admin/android/`。

如果使用单独的下载子域名，将 `android/` 中的内容作为该子域名的站点根目录，并配置 HTTPS。`.apk` 的 MIME 类型可设为 `application/vnd.android.package-archive`。

现有 APK 为安卓体验构建。应用内代理跳过了服务器证书校验，且 APK 使用调试签名。面向广泛用户正式发布前，建议恢复证书校验，使用生产签名重新打包并实机验证。
