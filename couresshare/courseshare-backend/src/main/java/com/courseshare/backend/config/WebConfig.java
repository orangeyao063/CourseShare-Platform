package com.courseshare.backend.config;

import com.courseshare.backend.repository.MaterialRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.resource.PathResourceResolver;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * 把本地上传目录映射为静态资源：
 *   GET /api/files/xxx  → {courseshare.upload.dir}/xxx   （推荐，走 /api 反代，dev/prod 都通）
 *   GET /uploads/xxx    → 同上（兼容旧地址）
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final MaterialRepository materials;

    public WebConfig(MaterialRepository materials) {
        this.materials = materials;
    }

    @Value("${courseshare.upload.dir:./uploads}")
    private String uploadDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        File dir = new File(uploadDir).getAbsoluteFile();
        if (!dir.exists()) {
            dir.mkdirs();
        }
        String location = dir.toURI().toString();
        if (!location.endsWith("/")) {
            location = location + "/";
        }

        registry.addResourceHandler("/api/files/**", "/uploads/**")
                .addResourceLocations(location)
                .setCachePeriod(0)
                .resourceChain(false)
                .addResolver(materialResolver(true));
        registry.addResourceHandler("/api/admin/material-files/**")
                .addResourceLocations(location)
                .setCachePeriod(0)
                .resourceChain(false)
                .addResolver(materialResolver(false));
    }

    private PathResourceResolver materialResolver(boolean publishedOnly) {
        return new PathResourceResolver() {
            @Override
            protected Resource getResource(String resourcePath, Resource location) throws IOException {
                Resource resource = super.getResource(resourcePath, location);
                if (resource == null) {
                    return null;
                }
                List<String> urls = List.of("/api/files/" + resourcePath, "/uploads/" + resourcePath);
                boolean accessible = publishedOnly
                        ? materials.existsByFileUrlInAndStatus(urls, "active") : materials.existsByFileUrlIn(urls);
                return accessible ? resource : null;
            }
        };
    }
}
