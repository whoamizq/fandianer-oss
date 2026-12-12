package com.fandianer;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 饭点儿服务端启动类
 */
@EnableScheduling
@MapperScan("com.fandianer.domain.mapper")
@SpringBootApplication
public class FandianerApplication {

    public static void main(String[] args) {
        SpringApplication.run(FandianerApplication.class, args);
    }
}
