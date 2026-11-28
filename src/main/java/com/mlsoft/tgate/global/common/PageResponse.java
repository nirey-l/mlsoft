package com.mlsoft.tgate.global.common;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * Spring Data Page 를 API 응답용으로 단순화한 페이지네이션 포맷.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last
) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isLast()
        );
    }
}
