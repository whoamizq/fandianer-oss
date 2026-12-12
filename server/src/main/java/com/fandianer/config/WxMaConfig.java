package com.fandianer.config;

import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.api.impl.WxMaServiceImpl;
import cn.binarywang.wx.miniapp.config.impl.WxMaDefaultConfigImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 微信小程序客户端。
 * 手动装配而不是用 starter，好处是 appid 没填也能正常启动，本地调试不卡。
 */
@Slf4j
@Configuration
public class WxMaConfig {

    @Value("${app.wx.appid:}")
    private String appid;

    @Value("${app.wx.secret:}")
    private String secret;

    @Bean
    public WxMaService wxMaService() {
        WxMaDefaultConfigImpl config = new WxMaDefaultConfigImpl();
        config.setAppid(appid);
        config.setSecret(secret);
        config.setMsgDataFormat("JSON");

        WxMaServiceImpl service = new WxMaServiceImpl();
        service.setWxMaConfig(config);

        if (appid == null || appid.isBlank()) {
            log.warn("微信 appid 未配置，正式登录接口不可用；本地可用 mock 模式登录");
        }
        return service;
    }
}
