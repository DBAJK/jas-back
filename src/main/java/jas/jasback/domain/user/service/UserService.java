package jas.jasback.domain.user.service;

import jakarta.servlet.http.HttpSession;
import jas.jasback.com.BaseMap;
import jas.jasback.domain.user.dao.UserDao;
import static jas.jasback.com.utilMap.*;

import jas.jasback.util.OtpService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;


@Service
@RequiredArgsConstructor
public class UserService {
    private final UserDao userDao;
    private final OtpService otpService;

    public BaseMap userLogin(BaseMap body) {
        int flag = 0;
        BaseMap user = fromDbMap(userDao.userLogin(body));

        return new BaseMap().set("user", user).set("flag", flag);
    }
}
