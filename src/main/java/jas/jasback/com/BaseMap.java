package jas.jasback.com;

import org.springframework.jdbc.support.JdbcUtils;

import java.util.HashMap;
import java.util.Map;

public class BaseMap extends HashMap<String, Object>{

    public BaseMap set(String key, Object value) {
        this.put(key, value);
        return this;
    }

    public Object getString(String key) {
        return this.get(key);
    }

    public BaseMap setMap(Map<String, String[]> inputMap) {
        for (String key : inputMap.keySet()) {
            this.put(key, inputMap.get(key)[0]);
        }
        return this;
    }

    @Override
    public Object put(String key, Object value) {
        // 스프링이 기본 제공하는 유틸을 사용해 대문자_언더바(MENU_NM)를 카멜케이스(menuNm)로 변환합니다.
        String camelKey = JdbcUtils.convertUnderscoreNameToPropertyName(key);

        // 변환된 키값으로 부모(HashMap)에게 저장을 넘깁니다.
        return super.put(camelKey, value);
    }


}