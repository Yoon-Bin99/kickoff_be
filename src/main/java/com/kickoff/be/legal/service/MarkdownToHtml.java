package com.kickoff.be.legal.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 약관·개인정보처리방침을 HTML 로 옮긴다 (계약서 §3, v1.21.0 / 확장 2026-12-04).
 *
 * <b>범용 마크다운 변환기가 아니다.</b> 저 두 문서가 실제로 쓰는 것만 다룬다 —
 * 제목(h1·h2·h3), 문단, 번호 목록, 불릿 목록, <b>한 단계 중첩 목록</b>, 항목 안에 이어지는
 * 문단, 표, 굵게, 인라인 코드. 라이브러리를 들이지 않은 이유는 기술 스택이 확정돼 있고,
 * 문서 두 장을 위해 의존성을 늘릴 값어치가 없어서다.
 *
 * <b>대신 지원 범위를 테스트가 지킨다.</b> 문서에 링크·코드블록·인용처럼 여기서 못 다루는
 * 구문이 새로 들어오면 {@code LegalDocumentTest} 가 먼저 깨진다. 그게 없으면 어떻게 되냐면,
 * 새 구문이 <b>날것 그대로 화면에 찍힌다</b> — 서버는 200 을 내고 로그도 조용하다. 약관
 * 페이지에 {@code [문의](mailto:...)} 가 그대로 보이는데 아무도 모르는 상태가 된다.
 *
 * <b>번호가 되돌아가지 않게 하는 것이 이 변환기에서 가장 조심스러운 부분이다.</b> 약관에서
 * 번호는 조항 번호다. 항목 안에 중첩 목록이나 이어지는 문단이 있을 때 목록을 거기서 닫아
 * 버리면 다음 항목이 새 목록으로 시작해 "1., 2., 1." 이 된다 — 조문을 가리켜 이야기할 수
 * 없게 되는데, 서버는 200 이고 로그도 조용하다.
 *
 * 입력은 우리가 쓴 문서지만 이스케이프는 그대로 한다. 문서에 부등호가 들어오는 날
 * 조용히 태그로 해석되는 걸 막는 비용이 거의 없다.
 */
public final class MarkdownToHtml {

    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern CODE = Pattern.compile("`([^`]+)`");
    private static final Pattern ORDERED = Pattern.compile("^(\\d+)\\. (.*)$");
    private static final Pattern TABLE_DIVIDER = Pattern.compile("^\\|[\\s|:-]+\\|$");

    private MarkdownToHtml() {
    }

    public static String render(String markdown) {
        List<String> out = new ArrayList<>();
        String[] lines = markdown.replace("\r\n", "\n").split("\n", -1);

        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            String trimmed = line.strip();

            if (trimmed.isEmpty()) {
                i++;
            } else if (trimmed.startsWith("### ")) {
                out.add("<h3>" + inline(trimmed.substring(4)) + "</h3>");
                i++;
            } else if (trimmed.startsWith("## ")) {
                out.add("<h2>" + inline(trimmed.substring(3)) + "</h2>");
                i++;
            } else if (trimmed.startsWith("# ")) {
                out.add("<h1>" + inline(trimmed.substring(2)) + "</h1>");
                i++;
            } else if (trimmed.startsWith("|")) {
                i = table(lines, i, out);
            } else if (ORDERED.matcher(trimmed).matches()) {
                i = list(lines, i, out, true);
            } else if (trimmed.startsWith("- ")) {
                i = list(lines, i, out, false);
            } else {
                i = paragraph(lines, i, out);
            }
        }
        return String.join("\n", out);
    }

    /**
     * 표. 첫 줄이 머리글, 둘째 줄이 {@code |---|---|} 구분선이다.
     *
     * 구분선이 없으면 표로 보지 않고 문단으로 되돌린다 — 마크다운에서도 그게 표가 아니라서,
     * 여기서 억지로 표를 만들면 원본을 마크다운 뷰어로 볼 때와 화면이 달라진다.
     */
    private static int table(String[] lines, int start, List<String> out) {
        if (start + 1 >= lines.length || !TABLE_DIVIDER.matcher(lines[start + 1].strip()).matches()) {
            return paragraph(lines, start, out);
        }
        out.add("<table>");
        out.add("<thead>" + row(lines[start], "th") + "</thead>");
        out.add("<tbody>");
        int i = start + 2;
        while (i < lines.length && lines[i].strip().startsWith("|")) {
            out.add(row(lines[i], "td"));
            i++;
        }
        out.add("</tbody>");
        out.add("</table>");
        return i;
    }

    private static String row(String line, String cellTag) {
        String body = line.strip();
        body = body.substring(1, body.length() - (body.endsWith("|") ? 1 : 0));
        StringBuilder sb = new StringBuilder("<tr>");
        for (String cell : body.split("\\|", -1)) {
            sb.append("<").append(cellTag).append(">")
              .append(inline(cell.strip()))
              .append("</").append(cellTag).append(">");
        }
        return sb.append("</tr>").toString();
    }

    /**
     * 목록 하나.
     *
     * <b>항목 사이의 빈 줄에서 닫지 않는다.</b> 항목 안에 중첩 목록이나 이어지는 문단이
     * 있으면 그 뒤에 빈 줄이 오고 다음 항목이 이어지는데, 거기서 목록을 닫으면 다음 항목이
     * 새 목록이 되어 <b>번호가 1 로 되돌아간다.</b> 그래서 빈 줄 너머를 먼저 들여다보고,
     * 같은 층의 항목이면 이어서 담는다.
     */
    private static int list(String[] lines, int start, List<String> out, boolean ordered) {
        String tag = ordered ? "ol" : "ul";
        out.add("<" + tag + ">");
        int i = start;
        while (true) {
            int at = skipBlank(lines, i);
            if (at >= lines.length) {
                i = at;
                break;
            }
            String t = lines[at].strip();
            String item;
            if (isIndented(lines[at])) {
                break;
            } else if (ordered) {
                Matcher m = ORDERED.matcher(t);
                if (!m.matches()) {
                    break;
                }
                item = m.group(2);
            } else if (t.startsWith("- ")) {
                item = t.substring(2);
            } else {
                break;
            }
            i = item(lines, at + 1, item, out);
        }
        out.add("</" + tag + ">");
        return i;
    }

    /**
     * 항목 하나를 {@code <li>} 로 만든다 — 그 항목에 딸린 것을 전부 안에 담는다.
     *
     * 세 가지가 딸려 올 수 있다.
     * <ul>
     *   <li>바로 다음 줄부터 이어지는 들여쓴 줄 — 항목 문장이 길어 줄을 나눈 것이다.
     *       한 문장으로 이어 붙인다</li>
     *   <li>들여쓴 {@code - } 줄들 — 한 단계 중첩 목록. {@code <li>} 안의 {@code <ul>} 이 된다</li>
     *   <li>빈 줄 뒤에 같은 들여쓰기로 이어지는 문단 — 그 항목에 속한 설명이다.
     *       {@code <li>} 안의 {@code <p>} 가 된다</li>
     * </ul>
     *
     * <b>들여쓰기가 있는 줄만 가져온다.</b> 들여쓰지 않은 줄은 목록이 끝나고 새 문단이
     * 시작된 것으로 본다 — 원문이 그렇게 쓰여 있고, 넓게 잡으면 목록 뒤 문단이 항목 안으로
     * 빨려 들어간다.
     */
    private static int item(String[] lines, int start, String item, List<String> out) {
        StringBuilder raw = new StringBuilder(item);
        int i = start;
        // 빈 줄 없이 바로 이어지는 들여쓴 줄은 같은 문장이다. 원문을 모아 한 번에
        // 변환한다 — 줄마다 변환하면 두 줄에 걸친 **굵게** 가 끊긴다.
        while (i < lines.length && isPlainContinuation(lines[i])) {
            raw.append(' ').append(lines[i].strip());
            i++;
        }

        StringBuilder li = new StringBuilder(inline(raw.toString()));
        while (true) {
            int at = skipBlank(lines, i);
            if (at >= lines.length || !isIndented(lines[at]) || lines[at].strip().isEmpty()) {
                break;
            }
            String t = lines[at].strip();
            if (t.startsWith("- ")) {
                i = nested(lines, at, li);
            } else if (ORDERED.matcher(t).matches()) {
                // 들여쓴 번호 목록은 지원 범위 밖이다. 여기서 끊으면 그 줄이 날것으로
                // 보이므로 LegalDocumentTest 가 먼저 잡는다.
                break;
            } else {
                i = indentedParagraph(lines, at, li);
            }
        }
        out.add("<li>" + li + "</li>");
        return i;
    }

    /**
     * 한 단계 중첩 목록. <b>더 깊은 단계는 다루지 않는다</b> — 두 단계로 들여쓴 줄은
     * 바로 위 불릿의 이어지는 줄로 빨려 들어가므로, 문서에 들어오면
     * {@code LegalDocumentTest} 가 먼저 잡는다.
     */
    private static int nested(String[] lines, int start, StringBuilder li) {
        li.append("<ul>");
        int i = start;
        while (i < lines.length && isIndented(lines[i]) && lines[i].strip().startsWith("- ")) {
            StringBuilder raw = new StringBuilder(lines[i].strip().substring(2));
            i++;
            while (i < lines.length && isPlainContinuation(lines[i])) {
                raw.append(' ').append(lines[i].strip());
                i++;
            }
            li.append("<li>").append(inline(raw.toString())).append("</li>");
        }
        li.append("</ul>");
        return i;
    }

    /** 항목 안에 이어지는 문단. 빈 줄이나 들여쓰지 않은 줄에서 끝난다. */
    private static int indentedParagraph(String[] lines, int start, StringBuilder li) {
        StringBuilder raw = new StringBuilder();
        int i = start;
        while (i < lines.length && isPlainContinuation(lines[i])) {
            if (raw.length() > 0) {
                raw.append(' ');
            }
            raw.append(lines[i].strip());
            i++;
        }
        li.append("<p>").append(inline(raw.toString())).append("</p>");
        return i;
    }

    /** 다음 비어 있지 않은 줄의 자리. 없으면 길이. */
    private static int skipBlank(String[] lines, int start) {
        int i = start;
        while (i < lines.length && lines[i].strip().isEmpty()) {
            i++;
        }
        return i;
    }

    /** 앞에 공백이 있는 줄인지. 빈 줄은 아니다. */
    private static boolean isIndented(String line) {
        String trimmed = line.strip();
        return !trimmed.isEmpty() && !line.equals(trimmed);
    }

    /** 들여쓴 줄이면서 목록 표시가 아닌 줄 — 앞 항목의 계속이다. */
    private static boolean isPlainContinuation(String line) {
        if (!isIndented(line)) {
            return false;
        }
        String trimmed = line.strip();
        return !trimmed.startsWith("- ") && !trimmed.startsWith("* ")
                && !ORDERED.matcher(trimmed).matches();
    }

    /**
     * 문단. 빈 줄이 나올 때까지 이어 붙인다 — 원본이 가독성 때문에 줄을 나눠 놨을 뿐
     * 한 문단이기 때문이다. 줄마다 {@code <p>} 를 만들면 문장이 토막 나 보인다.
     */
    private static int paragraph(String[] lines, int start, List<String> out) {
        StringBuilder sb = new StringBuilder();
        int i = start;
        while (i < lines.length) {
            String t = lines[i].strip();
            if (t.isEmpty() || t.startsWith("#") || t.startsWith("|") || t.startsWith("- ")
                    || ORDERED.matcher(t).matches()) {
                break;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(t);
            i++;
        }
        out.add("<p>" + inline(sb.toString()) + "</p>");
        // 첫 줄이 이미 다른 블록의 시작이면 여기서 한 줄도 안 먹고 무한 반복이 된다.
        return i == start ? start + 1 : i;
    }

    /**
     * 줄 안의 표시 — 굵게와 인라인 코드.
     *
     * <b>이스케이프를 먼저 한다.</b> 코드 안의 내용도 그래서 이스케이프된 채로 들어간다 —
     * 방침이 쿠키 이름 같은 것을 코드로 적는데, 거기 부등호가 들어오는 날 태그로 해석되면
     * 안 된다.
     */
    private static String inline(String text) {
        String escaped = text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
        String coded = CODE.matcher(escaped).replaceAll("<code>$1</code>");
        return BOLD.matcher(coded).replaceAll("<strong>$1</strong>");
    }
}
