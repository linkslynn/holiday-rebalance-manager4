package com.tiaoxiu.v4.config;

import com.tiaoxiu.v4.security.JwtFilter;
import com.tiaoxiu.v4.security.PermInterceptor;
import com.tiaoxiu.v4.security.RateLimitInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    @Value("${app.cors.allowed-origins}")
    private String origins;

    private final com.tiaoxiu.v4.service.PermissionService perms;

    public WebConfig(com.tiaoxiu.v4.service.PermissionService perms) {
        this.perms = perms;
    }

    @Bean
    public BCryptPasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    /** 统一安全响应头（防止 MIME 嗅探、点击劫持、XSS 注入）。 */
    @Bean
    public FilterRegistrationBean<jakarta.servlet.Filter> securityHeaders() {
        FilterRegistrationBean<jakarta.servlet.Filter> bean = new FilterRegistrationBean<>(
                new jakarta.servlet.Filter() {
                    @Override
                    public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res,
                                         jakarta.servlet.FilterChain chain)
                            throws java.io.IOException, jakarta.servlet.ServletException {
                        jakarta.servlet.http.HttpServletResponse r = (jakarta.servlet.http.HttpServletResponse) res;
                        r.setHeader("X-Content-Type-Options", "nosniff");
                        r.setHeader("X-Frame-Options", "SAMEORIGIN");
                        r.setHeader("Referrer-Policy", "same-origin");
                        r.setHeader("Content-Security-Policy",
                                "default-src 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; "
                                + "script-src 'self'; object-src 'none'; frame-ancestors 'self'");
                        chain.doFilter(req, res);
                    }
                });
        bean.addUrlPatterns("/*");
        bean.setOrder(0);
        return bean;
    }

    @Bean
    public FilterRegistrationBean<JwtFilter> jwtFilterRegistration(JwtFilter filter) {
        FilterRegistrationBean<JwtFilter> bean = new FilterRegistrationBean<>(filter);
        bean.addUrlPatterns("/api/*");
        bean.setOrder(1);
        return bean;
    }

    @Override
    public void addInterceptors(org.springframework.web.servlet.config.annotation.InterceptorRegistry registry) {
        registry.addInterceptor(new RateLimitInterceptor()).addPathPatterns("/api/**");
        registry.addInterceptor(new PermInterceptor(perms)).addPathPatterns("/api/**");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(origins.split(","))
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
