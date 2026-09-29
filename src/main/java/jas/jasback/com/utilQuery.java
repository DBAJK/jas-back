package jas.jasback.com;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public class utilQuery {
    public static BaseMap updateQuery(BaseMap map) {
        ServletRequestAttributes attr =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        HttpServletRequest request = attr.getRequest();

        if (attr == null) {
            return map;
        }

        String loginUserId = (String) request.getAttribute("loginUserId");

        return map.set("loginUserId", loginUserId);
    }
}
