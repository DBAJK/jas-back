package jas.jasback.domain.chat.service;

import jas.jasback.com.BaseMap;

import java.util.ArrayList;
import java.util.List;

/**
 * 표준봇 카드 JSON 생성
 * <pre>
 * { title, rows: [{label, value, tone}], buttons: [{label, action, ...}], statusText, statusTone, data: {...} }
 * </pre>
 * tone : ok(초록) / warn(주황) / danger(빨강) / muted(회색)
 * 버튼 action 은 화면(ChatRoom.jsx)의 onCardAction 에서 처리한다.
 */
public class CardBuilder {
    private final String title;
    private final List<BaseMap> rows = new ArrayList<>();
    private final List<BaseMap> buttons = new ArrayList<>();
    private final BaseMap data = new BaseMap();
    private String statusText;
    private String statusTone;

    public CardBuilder(String title) {
        this.title = title;
    }

    public CardBuilder row(String label, String value) {
        return row(label, value, null);
    }

    public CardBuilder row(String label, String value, String tone) {
        rows.add(new BaseMap()
                .set("label", label)
                .set("value", value)
                .set("tone", tone));
        return this;
    }

    /**
     * @param params 버튼 옵션 key, value 순서 (예: "reqSn", 12, "primary", true)
     */
    public CardBuilder button(String label, String action, Object... params) {
        BaseMap button = new BaseMap()
                .set("label", label)
                .set("action", action);
        for (int i = 0; i + 1 < params.length; i += 2) {
            button.set(String.valueOf(params[i]), params[i + 1]);
        }
        buttons.add(button);
        return this;
    }

    public CardBuilder data(String key, Object value) {
        data.set(key, value);
        return this;
    }

    public CardBuilder status(String text, String tone) {
        this.statusText = text;
        this.statusTone = tone;
        return this;
    }

    public BaseMap build() {
        return new BaseMap()
                .set("title", title)
                .set("rows", rows)
                .set("buttons", buttons)
                .set("statusText", statusText)
                .set("statusTone", statusTone)
                .set("data", data);
    }

    /** 목록 모달 · CSV 다운로드용 표 데이터 */
    public static BaseMap table(String title, List<String[]> columns, List<BaseMap> rows) {
        List<BaseMap> columnList = new ArrayList<>();
        for (String[] column : columns) {
            columnList.add(new BaseMap().set("field", column[0]).set("title", column[1]));
        }
        return new BaseMap()
                .set("title", title)
                .set("columns", columnList)
                .set("rows", rows);
    }
}
