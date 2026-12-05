package pe.edu.utp.icastay.user;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import pe.edu.utp.icastay.auth.JwtTokenService;

/** FIX-06: SUPER_ADMIN edits profile data and optionally sets a new password. */
@SpringBootTest(properties = "icastay.security.jwt.secret=12345678901234567890123456789012")
@Transactional
class SuperadminUserProfileIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy security;
    @Autowired JwtTokenService tokens;
    @Autowired PasswordEncoder encoder;
    MockMvc mvc;

    @BeforeEach void setup() { mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build(); }

    @Test void updatesNameAndEmailKeepingPasswordWhenBlank() throws Exception {
        UUID id = user("HOTEL_ADMIN", "ACTIVE");
        String email = "Nuevo-" + id + "@Example.test";
        for (String password : new String[] { "", null }) {
            var body = new java.util.HashMap<String, Object>(Map.of("name", "  Nombre Editado  ", "email", email));
            body.put("password", password);
            send(id, bearer("SUPER_ADMIN"), body).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Nombre Editado"))
                .andExpect(jsonPath("$.email").value(email.toLowerCase()))
                .andExpect(jsonPath("$.role").value("HOTEL_ADMIN")).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.password").doesNotExist()).andExpect(jsonPath("$.passwordHash").doesNotExist());
        }
        send(id, bearer("SUPER_ADMIN"), Map.of("name", "Sin clave", "email", email)).andExpect(status().isOk());
        assertEquals("original-hash", jdbc.queryForObject("select password_hash from users where id=?", String.class, id));
        assertEquals(0L, jdbc.queryForObject("select token_version from users where id=?", Long.class, id));
    }

    @Test void newPasswordIsBcryptHashedRevokesTokensAndIsNeverReturned() throws Exception {
        UUID id = user("USER", "INACTIVE");
        send(id, bearer("SUPER_ADMIN"), Map.of("name", "Usuario", "email", id + "@example.test", "password", "NuevaClave123"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVE"))
            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("NuevaClave123"))))
            .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("$2"))));
        String hash = jdbc.queryForObject("select password_hash from users where id=?", String.class, id);
        assertTrue(hash.startsWith("$2"));
        assertTrue(encoder.matches("NuevaClave123", hash));
        assertEquals(1L, jdbc.queryForObject("select token_version from users where id=?", Long.class, id));
        assertEquals("USER", jdbc.queryForObject("select role from users where id=?", String.class, id));
    }

    @Test void rejectsDuplicateEmailCaseInsensitively() throws Exception {
        UUID taken = user("USER", "ACTIVE"), id = user("USER", "ACTIVE");
        send(id, bearer("SUPER_ADMIN"), Map.of("name", "X", "email", (taken + "@example.test").toUpperCase()))
            .andExpect(status().isConflict());
        send(id, bearer("SUPER_ADMIN"), Map.of("name", "Mismo correo", "email", id + "@example.test")).andExpect(status().isOk());
    }

    @Test void rejectsInvalidDataAndAnyRoleOrStatusChange() throws Exception {
        UUID id = user("USER", "ACTIVE");
        String email = id + "@example.test";
        for (Map<String, Object> body : List.<Map<String, Object>>of(
                Map.of("name", " ", "email", email), Map.of("name", "x".repeat(161), "email", email),
                Map.of("name", "Ok", "email", "no-es-correo"), Map.of("name", "Ok"), Map.of("email", email),
                Map.of("name", "Ok", "email", email, "password", "corta"),
                Map.of("name", "Ok", "email", email, "password", "ñ".repeat(37)),
                Map.of("name", "Ok", "email", email, "password", 12345678),
                Map.of("name", "Ok", "email", email, "role", "SUPER_ADMIN"),
                Map.of("name", "Ok", "email", email, "status", "INACTIVE"),
                Map.of("name", "Ok", "email", email, "passwordHash", "x"))) {
            send(id, bearer("SUPER_ADMIN"), body).andExpect(status().isBadRequest());
        }
        assertEquals(Map.of("role", "USER", "status", "ACTIVE", "name", "Original", "password_hash", "original-hash"),
            jdbc.queryForMap("select role,status,name,password_hash from users where id=?", id));
    }

    @Test void requiresActiveSuperadminAndExistingTarget() throws Exception {
        UUID id = user("USER", "ACTIVE");
        Map<String, Object> body = Map.of("name", "Escalada", "email", id + "@example.test", "password", "OtraClave123");
        mvc.perform(patch("/api/v1/superadmin/users/" + id).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        for (String role : List.of("USER", "HOTEL_ADMIN")) send(id, bearer(role), body).andExpect(status().isForbidden());
        send(UUID.randomUUID(), bearer("SUPER_ADMIN"), body).andExpect(status().isNotFound());
        assertEquals("Original", jdbc.queryForObject("select name from users where id=?", String.class, id));
    }

    private ResultActions send(UUID id, String bearer, Map<String, Object> body) throws Exception {
        return mvc.perform(patch("/api/v1/superadmin/users/" + id).header("Authorization", bearer)
            .contentType(MediaType.APPLICATION_JSON).content(tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(body)));
    }

    private UUID user(String role, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into users(id,name,email,password_hash,role,status) values(?,'Original',?,'original-hash',?,?)",
            id, id + "@example.test", role, status);
        return id;
    }

    private String bearer(String role) {
        var user = mock(UserEntity.class);
        var id = UUID.randomUUID();
        jdbc.update("insert into users(id,name,email,password_hash,role) values(?, 'Actor', ?, 'unused', ?)", id, id + "@example.test", role);
        when(user.getId()).thenReturn(id);
        when(user.getEmail()).thenReturn(id + "@example.test");
        when(user.getRole()).thenReturn(role);
        return "Bearer " + tokens.createToken(user);
    }
}
