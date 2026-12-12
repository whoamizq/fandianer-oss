package com.fandianer.config;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 双账号体系。
 * - /api/app/**   小程序用户，默认 StpLogic（StpUtil）
 * - /api/admin/** 后台管理员，独立 StpLogic（loginType = admin）
 * 两套登录态互不影响，共用同一个应用和同一份 Redis。
 */
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    public static final String ADMIN_LOGIN_TYPE = "admin";

    /** 后台管理员登录态。注册成 Bean 后 Sa-Token 会自动接管。 */
    @Bean
    public StpLogic adminStpLogic() {
        return new StpLogic(ADMIN_LOGIN_TYPE);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 小程序端
        registry.addInterceptor(new SaInterceptor(handle ->
                        SaRouter.match("/api/app/**")
                                .notMatch("/api/app/auth/login")
                                .check(r -> StpUtil.checkLogin())))
                .addPathPatterns("/api/app/**");

        // 后台端（v1 没有页面，但通道先留好，将来加 Controller 不用改这里）
        registry.addInterceptor(new SaInterceptor(handle ->
                        SaRouter.match("/api/admin/**")
                                .notMatch("/api/admin/auth/login")
                                .check(r -> SaManager.getStpLogic(ADMIN_LOGIN_TYPE).checkLogin())))
                .addPathPatterns("/api/admin/**");
    }
}
