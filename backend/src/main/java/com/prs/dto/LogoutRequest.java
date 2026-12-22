package com.prs.dto;

import lombok.Data;

@Data
public class LogoutRequest {
    private String refreshToken;
    private Boolean allDevices;
}
