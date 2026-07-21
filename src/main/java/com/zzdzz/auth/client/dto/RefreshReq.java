package com.zzdzz.auth.client.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class RefreshReq {
    @NotBlank
    private String refreshToken;
}
