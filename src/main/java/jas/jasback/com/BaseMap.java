package jas.jasback.com;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.HashMap;
import java.util.Map;

public class BaseMap extends HashMap<String, Object>{
    public BaseMap() {
        super();
    }

    @JsonCreator
    public BaseMap(Map<String, Object> map) {
        super();
        if (map != null) {
            this.putAll(map);
        }
    }

    public BaseMap set(String key, Object value) {
        super.put(key, value);
        return this;
    }

    public String getString(String key) {
        return this.get(key).toString();
    }

    public BaseMap setMap(Map<String, String[]> inputMap) {
        for (String key : inputMap.keySet()) {
            this.put(key, inputMap.get(key)[0]);
        }
        return this;
    }

    @Override
    public Object put(String key, Object value) {
        return super.put(toCamelKey(key), value);
    }

    // DB 컬럼명(MENU_NM, ID, C_YN)만 camelCase 로 변환하고, 이미 camelCase 인 키(menuNm)는 그대로 둔다.
    // JdbcUtils.convertUnderscoreNameToPropertyName 은 쓰지 않는다.
    //   - '_' 뒤가 아닌 대문자를 모두 소문자로 바꿔서 menuNm -> menunm 이 되고
    //   - 두 번째 글자가 '_' 인 이름(C_YN)은 첫 글자를 대문자로 만들어 C_YN -> CYn 이 된다.
    private static String toCamelKey(String key) {
        if (key == null || !(key.contains("_") || key.equals(key.toUpperCase()))) {
            return key;
        }

        StringBuilder result = new StringBuilder();
        boolean nextUpper = false;
        for (char c : key.toCharArray()) {
            if (c == '_') {
                nextUpper = true;
            } else if (nextUpper) {
                result.append(Character.toUpperCase(c));
                nextUpper = false;
            } else {
                result.append(Character.toLowerCase(c));
            }
        }
        return result.toString();
    }


}