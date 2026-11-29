package com.insurance.biz;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@MapperScan("com.insurance.biz.mapper")
// 打开定时任务：待支付订单超时关单靠它
@EnableScheduling
public class InsuranceBizApplication {
    public static void main(String[] args) {
        SpringApplication.run(InsuranceBizApplication.class, args);
    }
}