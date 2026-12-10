package com.kjh.auth.withdrawal.domain;

import java.util.regex.Pattern;

public final class WithdrawalRegion {
    private static final Pattern REGION = Pattern.compile(
            "^(?:서울(?:특별시)?|부산(?:광역시)?|대구(?:광역시)?|인천(?:광역시)?|광주(?:광역시)?"
            + "|대전(?:광역시)?|울산(?:광역시)?|경기(?:도)?|강원(?:도|특별자치도)?"
            + "|충청[남북]도|충[남북]|전라[남북]도|전북특별자치도|전[남북]"
            + "|경상[남북]도|경[남북]|제주(?:도|특별자치도)?)\\s+"
            + "([가-힣]{1,12}[시군구])(?:\\s+([가-힣]{1,12}구))?(?:\\s.*)?$");

    private WithdrawalRegion() {}

    public static String retain(String address) {
        if (address == null) {
            return "";
        }
        String normalized = address.strip().replaceAll("\\s+", " ");
        if (normalized.matches("^세종(?:특별자치시|시)(?:\\s.*)?$")) {
            return "세종특별자치시";
        }
        var match = REGION.matcher(normalized);
        if (!match.matches()) {
            return "";
        }
        return match.group(1) + (match.group(2) == null ? "" : " " + match.group(2));
    }
}
