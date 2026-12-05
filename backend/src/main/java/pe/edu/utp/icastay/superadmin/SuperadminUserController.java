package pe.edu.utp.icastay.superadmin;
import org.springframework.web.bind.annotation.*;
import pe.edu.utp.icastay.user.UserService;
import pe.edu.utp.icastay.user.SuperadminUserPage;
@RestController
@RequestMapping("/api/v1/superadmin/users")
public class SuperadminUserController {
    private static final java.util.Set<String> PROFILE_FIELDS = java.util.Set.of("name", "email", "password");
    private final UserService users;
    private final pe.edu.utp.icastay.auth.AuthService auth;
    public SuperadminUserController(UserService users, pe.edu.utp.icastay.auth.AuthService auth) { this.users = users; this.auth = auth; }
    /** Edits name, email and optionally the password. Any other key (role, status, ...) is rejected. */
    @PatchMapping("/{id}")
    public pe.edu.utp.icastay.user.SuperadminUserDetail profile(@PathVariable java.util.UUID id,
            @RequestBody java.util.Map<String, Object> body,
            @org.springframework.security.core.annotation.AuthenticationPrincipal pe.edu.utp.icastay.auth.AuthenticatedUser actor) {
        if (body == null || !PROFILE_FIELDS.containsAll(body.keySet()) || !(body.get("name") instanceof String name)
                || !(body.get("email") instanceof String email)
                || (body.get("password") != null && !(body.get("password") instanceof String))) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "datos de perfil invalidos");
        }
        users.requireActiveSuperAdmin(actor);
        auth.updateProfile(id, name, email, (String) body.get("password"));
        return users.findGlobal(id);
    }
    @PatchMapping("/{id}/status")
    public pe.edu.utp.icastay.user.SuperadminUserDetail status(@PathVariable java.util.UUID id,
            @RequestBody java.util.Map<String, Object> body,
            @org.springframework.security.core.annotation.AuthenticationPrincipal pe.edu.utp.icastay.auth.AuthenticatedUser actor) {
        if (body == null || body.size() != 1 || !(body.get("status") instanceof String status)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "estado invalido");
        }
        return users.changeStatus(id, new pe.edu.utp.icastay.user.UserStatusRequest(status), actor);
    }
    @GetMapping("/{id}")
    public pe.edu.utp.icastay.user.SuperadminUserDetail detail(@PathVariable java.util.UUID id) {
        return users.findGlobal(id);
    }
    @GetMapping
    public SuperadminUserPage list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) String q, @RequestParam(required = false) String role,
            @RequestParam(required = false) String status) {
        return users.listGlobal(page, q, role, status);
    }
}
