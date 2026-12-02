package com.kickoff.be.report.service;

import com.kickoff.be.common.Josa;
import com.kickoff.be.report.entity.ReportTargetType;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Properties;
import org.springframework.stereotype.Component;

/**
 * 통지 문구 (계약서 §7-2 — 법무 초안 3-3절, v1.35.0).
 *
 * <b>문구를 코드에 박지 않는다.</b> 이 문장들은 법이 요구하는 통지의 내용이고(정보통신망법
 * 제44조의2 제2항), 고치려면 법무 문서를 먼저 고쳐야 한다. 리소스 파일에 두면 무엇이
 * 나가는지 한눈에 보이고, 코드 수정 없이 맞춰 넣을 수 있다.
 *
 * <b>신고자가 누구인지는 어느 통지에도 들어가지 않는다</b> — 여기 어떤 문구도 신고자를
 * 가리키는 자리를 두지 않는다.
 */
@Component
public class ReportNotices {

    private static final String RESOURCE = "report-notice.properties";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy년 M월 d일");

    private final Properties messages;

    public ReportNotices() {
        this.messages = read();
        // 기동에서 멈추는 쪽을 택한다. 문구가 비면 통지가 빈 메시지로 나가는데, 그건
        // 에러 없이 "통지했다"로 기록되고 나중에 통지 의무를 못 지킨 것이 된다.
        for (String key : new String[]{"reporter.acted", "reporter.dismissed",
                "reported.hidden", "reported.hidden.operator", "reported.auto-hidden",
                "reported.removed", "reported.suspended", "reported.restored",
                "member.removed-by-operator"}) {
            if (messages.getProperty(key) == null || messages.getProperty(key).isBlank()) {
                throw new IllegalStateException(RESOURCE + " 에 " + key + " 문구가 없습니다.");
            }
        }
    }

    /** 신고자에게 — 조치함. */
    public String toReporterActed(String actionName) {
        return format("reporter.acted", actionName);
    }

    /** 신고자에게 — 조치하지 않음. */
    public String toReporterDismissed() {
        return format("reporter.dismissed");
    }

    /**
     * 게재자에게 — 운영자의 임시 가림.
     *
     * <b>신고를 말할 수 있는 건과 그럴 수 없는 건이 갈린다</b> (v1.40.0). 함께 닫히는
     * 처리 전 신고가 운영자 등록 건뿐이면 앱 안에 신고한 사람이 없다 — 그런 건에
     * "신고가 접수되어"라고 쓰면 사실과 다르다.
     *
     * @param byOperatorOnly 함께 닫히는 처리 전 신고가 모두 {@code OPERATOR} 경로인지
     */
    public String toReportedHidden(ReportTargetType targetType, OffsetDateTime until,
                                   String reasonName, boolean byOperatorOnly) {
        String key = byOperatorOnly ? "reported.hidden.operator" : "reported.hidden";
        return format(key, subject(targetType), DATE.format(until), reasonName);
    }

    /**
     * 감독에게 — 운영자가 명단의 한 줄을 지웠다 (계약서 §7-2, v1.40.0 / 문구 v1.40.1).
     *
     * <b>지워진 사람의 이름은 싣지 않는다.</b> 그 사람이 "내 이름을 빼 달라"고 해서
     * 지운 것인데, 통지가 다시 그 이름을 적으면 지운 보람이 없다.
     *
     * <b>대신 등번호·포지션으로 어느 줄인지 알려 준다.</b> 이름도 없고 표시도 없으면
     * 감독은 명단 서른 줄 가운데 무엇이 없어졌는지 알 수 없고, 그러면 "다시 적지 말아
     * 주세요"가 가리킬 대상이 없다. 둘 다 비어 있는 줄이 있으므로 괄호는 통째로 빠진다.
     *
     * @param backNumber   등번호. 없으면 null
     * @param positionName 포지션의 한글 이름({@code Position#displayName}). 없으면 null
     */
    public String toOwnerMemberRemoved(Integer backNumber, String positionName) {
        return format("member.removed-by-operator", rowLabel(backNumber, positionName));
    }

    /** {@code "(등번호 7, 공격수)"}, {@code "(등번호 7)"}, {@code "(공격수)"}, 또는 빈 문자열. */
    private String rowLabel(Integer backNumber, String positionName) {
        List<String> parts = new java.util.ArrayList<>(2);
        if (backNumber != null) {
            parts.add("등번호 " + backNumber);
        }
        if (positionName != null && !positionName.isBlank()) {
            parts.add(positionName);
        }
        return parts.isEmpty() ? "" : "(" + String.join(", ", parts) + ")";
    }

    /**
     * 게재자에게 — 신고 3건으로 자동 가림. "위반"이라고 단정하지 않는다.
     *
     * <b>기한 날짜를 함께 적는다</b> (법무 권고, v1.36.0). 운영자 조치로 가려졌을 때와
     * 같은 양식이어야 한다 — "최대 30일"만 적으면 언제까지 이의를 낼 수 있는지가
     * 받는 사람에게 날짜로 와닿지 않는다.
     */
    public String toReportedAutoHidden(ReportTargetType targetType, OffsetDateTime until) {
        return format("reported.auto-hidden", targetName(targetType), DATE.format(until));
    }

    public String toReportedRemoved(ReportTargetType targetType, String reasonName) {
        return format("reported.removed", subject(targetType), reasonName);
    }

    /**
     * 게재자에게 — 이용 제한 (v1.38.5).
     *
     * <b>끝나는 날짜를 함께 적는다</b> — "3일 동안"만 적으면 언제부터 센 3일인지
     * 받는 사람이 알 수 없다. 날짜는 그 계정에 실제로 걸린 기한과 같은 값이어야 한다.
     *
     * <b>무엇이 제한되는지는 적지 않는다.</b> 채팅 서버는 이용 제한을 보지 않으므로
     * "글쓰기·채팅이 제한된다"고 쓰면 사실과 달라진다.
     */
    public String toReportedSuspended(OffsetDateTime until, int days, String reasonName) {
        return format("reported.suspended", DATE.format(until), String.valueOf(days), reasonName);
    }

    public String toReportedRestored(ReportTargetType targetType) {
        return format("reported.restored", subject(targetType));
    }

    /**
     * 대상 이름에 주격 조사를 붙인다 — "모집글이", "리뷰가", "팀 소개가".
     *
     * 규칙 자체는 {@link Josa} 에 있다 — 매칭 알림 문구도 같은 규칙을 쓰므로(v1.38.3)
     * 두 벌로 두면 한쪽만 고쳐지는 날이 온다.
     */
    private String subject(ReportTargetType targetType) {
        return Josa.subject(targetName(targetType));
    }

    /** 통지에 쓰는 대상 이름. 팀은 "팀 소개"다 — 조치가 닿는 것이 소개뿐이다(§7-2). */
    private String targetName(ReportTargetType targetType) {
        return targetType == ReportTargetType.TEAM ? "팀 소개" : targetType.displayName();
    }

    private String format(String key, Object... args) {
        String template = messages.getProperty(key);
        return args.length == 0 ? template : MessageFormat.format(template, args);
    }

    private Properties read() {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException(RESOURCE + " 를 찾을 수 없습니다.");
            }
            Properties loaded = new Properties();
            // UTF-8 로 읽는다 — properties 의 기본은 ISO-8859-1 이라 한글이 깨진다.
            loaded.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return loaded;
        } catch (IOException e) {
            throw new IllegalStateException(RESOURCE + " 를 읽지 못했습니다.", e);
        }
    }
}
