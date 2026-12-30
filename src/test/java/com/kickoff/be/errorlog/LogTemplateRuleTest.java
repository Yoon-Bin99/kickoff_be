package com.kickoff.be.errorlog;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 우리 코드의 {@code log.error}·{@code log.warn} 첫 인자는 <b>문자열 상수</b>여야 한다
 * (계약서 §7-3 「BE 규칙」, v1.43.0).
 *
 * 오류 기록은 우리 코드 로그의 문장 <b>틀</b>을 남긴다. 틀이 코드에 적힌 상수라야 값이 섞이지 않는다 —
 * {@code log.error("실패 " + phone)} 처럼 값을 이어붙이면 그 값이 틀이 되어 그대로 저장된다. 그래서
 * 소스를 훑어 막는다.
 *
 * 허용하는 것: 문자열 리터럴(텍스트 블록 포함)과, 줄이 길어 리터럴끼리 {@code +} 로 이은 것(컴파일
 * 때 상수 하나가 된다). 변수·상수 이름·메서드 호출이 하나라도 섞이면 실패다. 로거는 롬복이 만드는
 * {@code log} 하나만 쓴다 — 다른 이름의 로거를 두면 이 검사를 비켜 가므로 그것도 막는다.
 */
class LogTemplateRuleTest {

    private static final Path MAIN = Path.of("src/main/java");
    private static final Pattern CALL = Pattern.compile("\\blog\\.(error|warn)\\s*\\(");
    private static final Pattern FLUENT = Pattern.compile("\\blog\\.at(Error|Warn)\\s*\\(");
    private static final Pattern OTHER_LOGGER = Pattern.compile("LoggerFactory\\.getLogger\\s*\\(");
    private static final Pattern LITERALS = Pattern.compile(
            "\\s*(\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\])*\")"
                    + "(\\s*\\+\\s*(\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\])*\"))*\\s*");

    @Test
    @DisplayName("우리 코드의 log.error·log.warn 첫 인자는 전부 문자열 상수다")
    void templatesAreConstants() throws IOException {
        List<String> violations = new ArrayList<>();
        int calls = 0;
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String code = withoutComments(Files.readString(file, StandardCharsets.UTF_8));
                Matcher matcher = CALL.matcher(code);
                while (matcher.find()) {
                    calls++;
                    String first = firstArgument(code, matcher.end());
                    if (!isConstant(first)) {
                        violations.add(where(file, code, matcher.start()) + "  " + first.strip());
                    }
                }
                Matcher fluent = FLUENT.matcher(code);
                while (fluent.find()) {
                    violations.add(where(file, code, fluent.start()) + "  log.atError/atWarn 금지");
                }
                Matcher other = OTHER_LOGGER.matcher(code);
                while (other.find()) {
                    violations.add(where(file, code, other.start()) + "  @Slf4j 의 log 만 쓴다");
                }
            }
        }
        assertThat(calls).as("훑은 호출이 있어야 한다 — 경로가 틀리면 0 이다").isGreaterThan(10);
        assertThat(violations).as("문자열 상수가 아닌 로그 틀").isEmpty();
    }

    @Test
    @DisplayName("검사기 자체 — 상수만 통과하고 값이 섞이면 걸린다")
    void checkerItself() {
        assertThat(isConstant(arg("log.error(\"실패\", e)"))).isTrue();
        assertThat(isConstant(arg("log.warn(\"앞 — \"\n + \"뒤 {}\", x)"))).isTrue();
        assertThat(isConstant(arg("log.warn(\"\"\"\n  긴 문장 {}\n  \"\"\", x)"))).isTrue();
        assertThat(isConstant(arg("log.warn(\"괄호 ( 와 , 쉼표\", x)"))).isTrue();

        assertThat(isConstant(arg("log.error(\"실패 \" + phone)"))).isFalse();
        assertThat(isConstant(arg("log.error(MESSAGE, e)"))).isFalse();
        assertThat(isConstant(arg("log.error(String.format(\"실패 %s\", v))"))).isFalse();
        assertThat(isConstant(arg("log.warn(\"실패 %s\".formatted(v))"))).isFalse();
        assertThat(isConstant(arg("log.warn(e.getMessage())"))).isFalse();
        assertThat(withoutComments("// log.error(\"a\" + b)\n/* log.warn(x) */ ok"))
                .doesNotContain("log.");
    }

    private static String arg(String call) {
        Matcher matcher = CALL.matcher(call);
        assertThat(matcher.find()).isTrue();
        return firstArgument(call, matcher.end());
    }

    private static boolean isConstant(String argument) {
        return LITERALS.matcher(argument).matches();
    }

    /** 여는 괄호 다음부터 최상위 쉼표나 닫는 괄호까지. 문자열·문자 리터럴 안의 기호는 건너뛴다. */
    private static String firstArgument(String code, int start) {
        int depth = 0;
        int i = start;
        while (i < code.length()) {
            char c = code.charAt(i);
            if (code.startsWith("\"\"\"", i)) {
                i = code.indexOf("\"\"\"", i + 3) + 3;
                continue;
            }
            if (c == '"' || c == '\'') {
                i = endOfQuoted(code, i, c);
                continue;
            }
            if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                if (depth == 0) {
                    break;
                }
                depth--;
            } else if (c == ',' && depth == 0) {
                break;
            }
            i++;
        }
        return code.substring(start, i);
    }

    /** 주석을 공백으로 바꾼다. 문자열 안의 {@code //} 는 그대로 둔다. */
    private static String withoutComments(String code) {
        StringBuilder out = new StringBuilder(code.length());
        int i = 0;
        while (i < code.length()) {
            if (code.startsWith("\"\"\"", i)) {
                int end = code.indexOf("\"\"\"", i + 3) + 3;
                out.append(code, i, end);
                i = end;
            } else if (code.charAt(i) == '"' || code.charAt(i) == '\'') {
                int end = endOfQuoted(code, i, code.charAt(i));
                out.append(code, i, end);
                i = end;
            } else if (code.startsWith("//", i)) {
                int end = code.indexOf('\n', i);
                i = end < 0 ? code.length() : end;
            } else if (code.startsWith("/*", i)) {
                int end = code.indexOf("*/", i + 2) + 2;
                out.append("\n".repeat((int) code.substring(i, end).chars()
                        .filter(ch -> ch == '\n').count()));
                i = end;
            } else {
                out.append(code.charAt(i++));
            }
        }
        return out.toString();
    }

    private static int endOfQuoted(String code, int open, char quote) {
        int i = open + 1;
        while (i < code.length() && code.charAt(i) != quote) {
            i += code.charAt(i) == '\\' ? 2 : 1;
        }
        return i + 1;
    }

    private static String where(Path file, String code, int offset) {
        long line = code.substring(0, offset).chars().filter(ch -> ch == '\n').count() + 1;
        return MAIN.relativize(file).toString().replace('\\', '/') + ":" + line;
    }
}
