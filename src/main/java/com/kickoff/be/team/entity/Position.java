package com.kickoff.be.team.entity;

/**
 * 팀원 포지션 (계약서 §1, v1.8.0).
 *
 * 화면 표기는 FE 가 매핑한다. 다만 <b>서버가 보내는 통지</b>에 들어갈 때는 여기 이름을
 * 쓴다 (계약서 §7-2, v1.40.1 — 명단 한 줄 삭제 통지) — 통지 문장은 서버가 만드는 것이라
 * FE 의 매핑에 기댈 수 없고, 두 벌로 두면 한쪽만 고쳐지는 날이 온다.
 */
public enum Position {

    GK("골키퍼"),
    DF("수비수"),
    MF("미드필더"),
    FW("공격수");

    private final String displayName;

    Position(String displayName) {
        this.displayName = displayName;
    }

    /** 통지에 싣는 한글 이름 (계약서 §7-2). */
    public String displayName() {
        return displayName;
    }
}
