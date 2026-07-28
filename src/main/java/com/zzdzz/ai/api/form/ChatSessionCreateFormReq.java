package com.zzdzz.ai.api.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 创建 ChatSession 入参。
 */
@Data
public class ChatSessionCreateFormReq implements Serializable {
    @NotBlank(message = "modelCode 不能为空")
    @Size(max = 64)
    String modelCode;

    @Size(max = 256)
    String title;
}