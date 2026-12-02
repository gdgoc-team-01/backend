package com.gdg.backend.domain.post;

/** AI 서버가 분류하는 물품 카테고리. 코드는 AI 서버의 CategoryCode와 같아야 한다. */
public enum PostCategory {

    WALLET,
    EARPHONES,
    BAG,
    UMBRELLA,
    CARD,
    COSMETICS,
    ELECTRONICS,
    KEY,
    ACCESSORY,
    CLOTHING,
    OTHER;

    /** AI 응답의 카테고리를 변환한다. 값이 없거나 모르는 코드면 OTHER로 처리한다. */
    public static PostCategory fromAi(String code) {
        if (code == null) {
            return OTHER;
        }
        try {
            return valueOf(code.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return OTHER;
        }
    }
}
