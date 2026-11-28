package com.mlsoft.tgate.domain.device.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 차단·해제 요청. 사유(reason)는 감사 로그에 남기므로 필수. */
public record DeviceBlockRequest(
        @NotBlank(message = "차단·해제 사유(reason)는 필수입니다.")
        @Size(max = 500)
        String reason
) {
}
