package com.kickoff.be.legal;

import static org.assertj.core.api.Assertions.assertThat;

import com.kickoff.be.legal.service.MarkdownToHtml;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * 변환기가 시행본 문서를 제대로 옮기는지 (계약서 §3, 2026-12-04).
 *
 * <b>왜 시행본 원문으로 돌리는가.</b> 손으로 만든 짧은 입력만 보면, 실제 문서가 쓰는
 * 모양을 놓친다. v3 문서를 그대로 테스트 자원에 두고 통째로 변환해서, 바뀐 문서가
 * 들어올 때 여기서 먼저 걸리게 한다.
 *
 * <b>가장 조심스러운 것은 번호다.</b> 약관의 번호는 조항 번호라서, 항목 안에 중첩 목록이나
 * 이어지는 문단이 있을 때 목록이 거기서 닫히면 다음 항목이 "1." 로 되돌아간다. 조문을
 * 가리켜 이야기할 수 없게 되는데 서버는 200 이고 로그도 조용하다 — 폰 화면을 들여다볼
 * 때까지 아무도 모른다.
 */
class MarkdownToHtmlTest {

    // ── 시행본 문서 전체

    /**
     * 변환기가 모르는 구문은 <b>날것 그대로 화면에 찍힌다</b>. 결과 HTML 에 마크다운
     * 표시가 남아 있지 않은지를 두 문서 전체에 대해 본다 — 원문 검사(어떤 구문이 있는가)와
     * 달리, 이쪽은 "그래서 제대로 옮겨졌는가"를 묻는다.
     */
    @Test
    @DisplayName("시행본 두 문서에 날것의 마크다운 표시가 남지 않는다")
    void releaseDocumentsLeaveNoRawMarkup() {
        for (String file : new String[]{"terms-v3.md", "privacy-policy-v3.md"}) {
            String html = MarkdownToHtml.render(read(file));

            assertThat(html).as(file + " — h3 가 안 옮겨졌다").doesNotContain("###");
            assertThat(html).as(file + " — 인라인 코드가 안 옮겨졌다").doesNotContain("`");
            assertThat(html).as(file + " — 굵게가 안 옮겨졌다").doesNotContain("**");
            // 중첩 목록의 "- " 가 그대로 남으면 줄 앞에 하이픈이 보인다
            assertThat(html).as(file + " — 목록 표시가 남았다").doesNotContain(">- ");
            assertThat(html).as(file + " — 들여쓴 목록 표시가 남았다")
                    .doesNotContain("   - ");
        }
    }

    @Test
    @DisplayName("h3 와 인라인 코드가 태그로 나간다")
    void h3AndCodeAreConverted() {
        String html = MarkdownToHtml.render(read("privacy-policy-v3.md"));

        assertThat(html).contains("<h3>1. 동의 없이 처리하는 정보</h3>");
        assertThat(html).contains("<code>kickoff_rt</code>");
    }

    /**
     * 제10조는 1~6번이고, 2번 안에 중첩 목록과 이어지는 문단이 있다
     * ({@code terms-v3.md:83-86}). <b>두 문서를 통틀어 이런 자리는 여기 하나다</b> —
     * 그래서 이 한 자리를 글자 단위로 본다.
     */
    @Test
    @DisplayName("항목 안의 중첩 목록과 이어지는 문단이 그 항목 안에 담긴다")
    void nestedListAndTrailingParagraphStayInsideTheItem() {
        String html = MarkdownToHtml.render(read("terms-v3.md"));

        String article10 = between(html, "<h2>제10조", "<h2>제11조");
        assertThat(article10)
                .as("중첩 목록이 li 안의 ul 로 들어가야 한다")
                .contains("<ul><li>삭제</li>");
        assertThat(article10)
                .as("중첩 목록 뒤의 문단이 같은 li 안에 남아야 한다")
                .contains("</ul><p>서비스에는 게시물 옆에 반박 내용을 싣는 기능이 없습니다.");

        // 그 li 가 닫힌 <b>뒤</b>에 3번이 온다 — 목록이 중간에 닫히지 않았다는 뜻이다
        assertThat(article10).contains("그 메일 주소로 알립니다.</p></li>\n"
                + "<li>권리 침해 여부를 판단하기 어렵거나");
    }

    /**
     * <b>번호가 되돌아가지 않는다.</b> 제10조의 {@code <ol>} 은 하나이고 항목이 여섯이다 —
     * 목록이 2번에서 닫혔다면 {@code <ol>} 이 둘로 쪼개지고 3번이 1 로 보인다.
     */
    @Test
    @DisplayName("중첩이 끼어도 번호 목록이 쪼개지지 않는다")
    void theOrderedListIsNotSplit() {
        String article10 = between(MarkdownToHtml.render(read("terms-v3.md")),
                "<h2>제10조", "<h2>제11조");

        assertThat(count(article10, "<ol>")).as("ol 이 하나여야 한다").isEqualTo(1);
        assertThat(count(article10, "<ul>")).as("중첩 목록은 하나다").isEqualTo(1);
        // 바깥 여섯 + 중첩 둘
        assertThat(count(article10, "<li>")).isEqualTo(8);
    }

    // ── 작은 입력으로 보는 규칙

    @Test
    @DisplayName("한 단계 중첩 목록은 li 안의 ul 이 된다")
    void oneLevelNesting() {
        String html = MarkdownToHtml.render("""
                1. 첫째
                2. 둘째
                   - 가
                   - 나
                3. 셋째
                """);

        assertThat(html).isEqualTo("<ol>\n<li>첫째</li>\n"
                + "<li>둘째<ul><li>가</li><li>나</li></ul></li>\n"
                + "<li>셋째</li>\n</ol>");
    }

    @Test
    @DisplayName("빈 줄을 사이에 둔 다음 항목도 같은 목록이다")
    void blankLineBetweenItemsDoesNotSplit() {
        String html = MarkdownToHtml.render("""
                1. 첫째

                2. 둘째
                """);

        assertThat(count(html, "<ol>")).isEqualTo(1);
        assertThat(html).contains("<li>첫째</li>", "<li>둘째</li>");
    }

    /** 목록 뒤의 <b>들여쓰지 않은</b> 문단은 목록 밖이다 — 넓게 잡으면 빨려 들어간다. */
    @Test
    @DisplayName("들여쓰지 않은 문단은 목록을 끝낸다")
    void unindentedParagraphEndsTheList() {
        String html = MarkdownToHtml.render("""
                1. 첫째
                2. 둘째

                바깥 문단입니다.
                """);

        assertThat(html).isEqualTo("<ol>\n<li>첫째</li>\n<li>둘째</li>\n</ol>\n"
                + "<p>바깥 문단입니다.</p>");
    }

    /** 빈 줄 없이 이어지는 들여쓴 줄은 <b>같은 문장</b>이다 — 문단이 아니다. */
    @Test
    @DisplayName("바로 이어지는 들여쓴 줄은 항목 문장에 붙는다")
    void continuationLineJoinsTheSentence() {
        String html = MarkdownToHtml.render("""
                1. 긴 문장이
                   줄을 나눠 적혀 있다.
                """);

        assertThat(html).isEqualTo("<ol>\n<li>긴 문장이 줄을 나눠 적혀 있다.</li>\n</ol>");
    }

    /** 두 줄에 걸친 굵게가 끊기면 안 된다 — 원문을 모아 한 번에 변환하는 이유다. */
    @Test
    @DisplayName("두 줄에 걸친 굵게도 이어진다")
    void boldAcrossLines() {
        String html = MarkdownToHtml.render("""
                1. **앞줄과
                   뒷줄에 걸친 굵게**
                """);

        assertThat(html).contains("<strong>앞줄과 뒷줄에 걸친 굵게</strong>");
    }

    /** 코드 안의 내용도 이스케이프된다 — 부등호가 들어오는 날 태그로 해석되면 안 된다. */
    @Test
    @DisplayName("인라인 코드 안도 이스케이프한다")
    void codeContentIsEscaped() {
        assertThat(MarkdownToHtml.render("`<script>` 라고 적혀 있다."))
                .isEqualTo("<p><code>&lt;script&gt;</code> 라고 적혀 있다.</p>");
    }

    // ── 헬퍼

    private static String read(String file) {
        try (InputStream in = new ClassPathResource("legal-v3/" + file).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("테스트 자원을 읽지 못했다: " + file, e);
        }
    }

    private static String between(String text, String from, String to) {
        int start = text.indexOf(from);
        int end = text.indexOf(to, start + 1);
        assertThat(start).as("시작 표지를 찾지 못했다: " + from).isNotNegative();
        assertThat(end).as("끝 표지를 찾지 못했다: " + to).isNotNegative();
        return text.substring(start, end);
    }

    private static int count(String text, String needle) {
        int n = 0;
        int at = text.indexOf(needle);
        while (at >= 0) {
            n++;
            at = text.indexOf(needle, at + needle.length());
        }
        return n;
    }
}
