package com.kickoff.be.report.dto;

import com.kickoff.be.report.entity.ReportReason;
import com.kickoff.be.report.entity.ReportSource;
import com.kickoff.be.report.entity.ReportTargetType;
import com.kickoff.be.report.entity.RightsHolder;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 운영자의 신고 등록 (계약서 §7-2 — {@code POST /api/admin/reports}, v1.40.0).
 *
 * 앱 밖에서 받은 신고(문의 주소로 온 메일)와 운영자가 직접 확인한 위반·작성자 본인의
 * 삭제 요청을 앱 안의 신고와 <b>같은 표</b>에 올려, 같은 조치 경로를 타게 한다.
 *
 * 앱 신고의 제한은 걸지 않는다 — 자기 것 신고 금지, 같은 대상 중복 409, 하루 10건 429.
 * 운영자는 이용자가 아니라 처리하는 쪽이라 그 제한들이 막으려는 일이 성립하지 않는다.
 */
public record AdminReportCreateRequest(

        /** {@code EMAIL} 또는 {@code OPERATOR}. {@code APP} 은 400 — 앱 신고의 경로다. */
        @NotNull(message = "접수 경로가 필요합니다.")
        ReportSource source,

        /** {@code POST}·{@code REVIEW}·{@code TEAM} 만. {@code CHAT_MESSAGE} 는 400. */
        @NotNull(message = "신고 대상 종류가 필요합니다.")
        ReportTargetType targetType,

        @NotNull(message = "신고 대상이 필요합니다.")
        Long targetId,

        @NotNull(message = "신고 사유가 필요합니다.")
        ReportReason reason,

        /**
         * {@code DEFAMATION} 일 때만 필수. <b>신고한 사람 기준</b>이다 — 메일을 보낸
         * 사람이 자기 권리를 말하면 {@code ME}, 작성자 본인의 요청도 {@code ME} 다.
         */
        RightsHolder rightsHolder,

        /**
         * 접수 메모 — 언제·어떤 경로로 받았는지.
         *
         * {@code ReportDetail.operatorNote} 로만 나가고 <b>어떤 통지에도 싣지 않는다.</b>
         * <b>신고한 사람의 이름·메일 주소는 적지 않는다</b> — 자유 입력이라 서버가 막지
         * 못하므로 FE 가 입력 칸 아래에 안내한다.
         */
        @Size(max = 500, message = "메모는 500자를 넘을 수 없습니다.")
        String note
) {
}
