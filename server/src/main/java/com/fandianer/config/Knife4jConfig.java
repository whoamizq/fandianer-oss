package com.fandianer.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 接口文档：http://localhost:8080/doc.html
 * 分两组，小程序端和后台端不混在一起。
 */
@Configuration
public class Knife4jConfig {

    @Bean
    public OpenAPI fandianerOpenApi() {
        return new OpenAPI().info(new Info()
                .title("饭点儿 API")
                .description("家庭用餐协作小程序接口")
                .version("v1.0"));
    }

    @Bean
    public GroupedOpenApi appApi() {
        return GroupedOpenApi.builder()
                .group("小程序端")
                .pathsToMatch("/api/app/**")
                .build();
    }

    @Bean
    public GroupedOpenApi adminApi() {
        return GroupedOpenApi.builder()
                .group("后台端")
                .pathsToMatch("/api/admin/**")
                .build();
    }
}
