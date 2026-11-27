package com.kickoff.be.user;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kickoff.be.support.IntegrationTestSupport;
import com.kickoff.be.user.entity.User;
import java.time.OffsetDateTime;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

/**
 * 응답의 시각은 소수점 <b>셋째 자리까지</b>다.
 *
 * <b>왜 자리수를 맞추는가.</b> 윈도우의 시계는 100ns 정밀도라 자르지 않으면 같은 응답
 * 안에서 {@code createdAt} 은 세 자리, 다른 칸은 여섯~일곱 자리로 나간다. 그러면
 * ① FE 가 한 가지 모양을 전제로 파싱하다 깨지고 ② 저장 전(메모리)과 저장 후(DB) 값이
 * 달라져 테스트가 환경에 따라 흔들린다. 그래서 값을 <b>만드는 자리</b>에서 자른다.
 *
 * 여기서 보는 것은 "자리수가 셋 이하"다. 값이 맞는지는 각 기능의 테스트가 본다.
 */
class TimestampPrecisionTest extends IntegrationTestSupport {

    /** 2026-11-27T11:22:33.123+09:00 — 소수점이 없거나 세 자리까지. */
    private static final String AT_MOST_MILLIS =
            "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,3})?[+-]\\d{2}:\\d{2}$";

    /** 이용 제한 기한 — v1.39.0 까지 마이크로초 6자리로 나가고 있었다. */
    @Test
    @DisplayName("suspendedUntil 은 밀리초까지만 나간다")
    void suspendedUntilIsMillis() throws Exception {
        User suspended = createUser("suspended@example.com", "제한계정", "010-1111-1111");
        transactionTemplate.executeWithoutResult(status -> userRepository
                .findById(suspended.getId()).orElseThrow()
                .suspendUntil(OffsetDateTime.now().plusDays(7)));

        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(suspended)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspendedUntil",
                        Matchers.matchesPattern(AT_MOST_MILLIS)));
    }

    /** 동의 시각도 같은 자리에서 나간다 — 기록할 때 잘라 둔다. */
    @Test
    @DisplayName("termsAgreedAt 은 밀리초까지만 나간다")
    void termsAgreedAtIsMillis() throws Exception {
        User user = createUser("user@example.com", "가입자", "010-2222-2222");

        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.termsAgreedAt",
                        Matchers.matchesPattern(AT_MOST_MILLIS)));
    }

    /** 이미 맞춰 둔 칸들도 함께 밟는다 — 한 응답 안에서 모양이 갈리면 안 된다. */
    @Test
    @DisplayName("createdAt·timestamp 도 같은 자리다")
    void otherTimestampsStayMillis() throws Exception {
        User user = createUser("author@example.com", "작성자", "010-3333-3333");
        var team = createTeam(user, "FC 새벽", "서울 강서구");
        var post = createPost(team, "토요일 아침");

        mockMvc.perform(get("/api/posts/{id}", post.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.createdAt", Matchers.matchesPattern(AT_MOST_MILLIS)));

        // 에러 응답의 timestamp
        mockMvc.perform(post("/api/posts")
                        .header(HttpHeaders.AUTHORIZATION, bearer(user))
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp", Matchers.matchesPattern(AT_MOST_MILLIS)));
    }
}
