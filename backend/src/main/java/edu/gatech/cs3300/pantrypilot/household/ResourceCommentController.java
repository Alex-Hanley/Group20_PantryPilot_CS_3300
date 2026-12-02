package edu.gatech.cs3300.pantrypilot.household;
import java.util.List; import java.util.UUID;
import org.springframework.http.HttpStatus; import org.springframework.security.core.annotation.AuthenticationPrincipal; import org.springframework.web.bind.annotation.*;
import edu.gatech.cs3300.pantrypilot.auth.CurrentUser; import jakarta.validation.Valid; import jakarta.validation.constraints.NotBlank; import jakarta.validation.constraints.NotNull; import jakarta.validation.constraints.Size;
@RestController @RequestMapping("/api/comments")
public class ResourceCommentController {
    public record CreateCommentRequest(@NotBlank String resourceType, @NotNull UUID resourceId, @NotBlank @Size(max=1000) String body) { }
    private final ResourceCommentService service; public ResourceCommentController(ResourceCommentService service) { this.service = service; }
    @GetMapping List<ResourceCommentService.Comment> list(@AuthenticationPrincipal CurrentUser user, @RequestParam String resourceType, @RequestParam UUID resourceId) { return service.list(user.id(), resourceType, resourceId); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED) ResourceCommentService.Comment add(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody CreateCommentRequest body) { return service.add(user.id(), body.resourceType(), body.resourceId(), body.body()); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) { service.delete(user.id(), id); }
}