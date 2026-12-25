package com.example.flowablepractice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private String creditBureauUrl = "http://localhost:8081/api/mock/credit-bureau";
    private String demoUserPassword = "test";

    public String getCreditBureauUrl() {
        return creditBureauUrl;
    }

    public void setCreditBureauUrl(String creditBureauUrl) {
        this.creditBureauUrl = creditBureauUrl;
    }

    public String getDemoUserPassword() {
        return demoUserPassword;
    }

    public void setDemoUserPassword(String demoUserPassword) {
        this.demoUserPassword = demoUserPassword;
    }
}
