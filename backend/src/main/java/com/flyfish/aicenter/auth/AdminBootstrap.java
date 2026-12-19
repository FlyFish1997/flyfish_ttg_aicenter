package com.flyfish.aicenter.auth;

import com.flyfish.aicenter.common.Ids;
import com.flyfish.aicenter.config.AdminProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 首次启动时创建一个管理员账号。只在用户表为空时动作，不覆盖已有账号。
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdminUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AdminProperties properties;

    public AdminBootstrap(AdminUserRepository userRepository, PasswordEncoder passwordEncoder,
                          AdminProperties properties) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) {
            return;
        }
        String username = properties.getUsername() == null ? "" : properties.getUsername().trim();
        String password = properties.getPassword();
        if (username.isEmpty() || password == null || password.isEmpty()) {
            log.warn("未创建管理员：app.admin.username 或 app.admin.password 为空");
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        AdminUserEntity user = new AdminUserEntity();
        user.setUserId(Ids.newId());
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setDisplayName("系统管理员");
        user.setRole(Roles.SUPER_ADMIN);
        user.setEnabled(true);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        userRepository.save(user);
        log.info("已创建初始管理员：{}", username);
        if ("admin".equals(username) && "admin123".equals(password)) {
            log.warn("当前使用默认管理员密码 admin123。部署时请设置环境变量 AICENTER_ADMIN_PASSWORD。");
        }
    }
}
