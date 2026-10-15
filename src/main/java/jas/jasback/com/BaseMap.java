package jas.jasback.com;

import com.fasterxml.jackson.annotation.JsonCreator;
import org.springframework.jdbc.support.JdbcUtils;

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

    private static String toCamelKey(String key) {
        if (key == null || key.contains("_") || key.equals(key.toUpperCase())) {
            return JdbcUtils.convertUnderscoreNameToPropertyName(key);
        }
        return key;
    }


}