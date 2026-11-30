package edu.gatech.cs3300.pantrypilot.household;
import java.math.BigDecimal; import java.util.*;
import org.springframework.http.HttpStatus; import org.springframework.security.core.annotation.AuthenticationPrincipal; import org.springframework.web.bind.annotation.*;
import edu.gatech.cs3300.pantrypilot.auth.CurrentUser; import jakarta.validation.Valid; import jakarta.validation.constraints.*;
@RestController @RequestMapping("/api/shopping-items") public class ShoppingItemController {
 public record CreateRequest(@NotBlank @Size(max=200)String name,@NotNull @Positive BigDecimal quantity,@NotBlank @Size(max=30)String unit){}
 public record AssignmentRequest(UUID userId){}
 private final ShoppingItemService service; public ShoppingItemController(ShoppingItemService service){this.service=service;}
 @GetMapping List<ShoppingItemService.Item> list(@AuthenticationPrincipal CurrentUser user){return service.list(user.id());}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) ShoppingItemService.Item create(@AuthenticationPrincipal CurrentUser user,@Valid @RequestBody CreateRequest body){return service.create(user.id(),body.name(),body.quantity(),body.unit());}
 @PutMapping("/{id}/assignment") ShoppingItemService.Item assign(@AuthenticationPrincipal CurrentUser user,@PathVariable UUID id,@Valid @RequestBody AssignmentRequest body){return service.assign(user.id(),id,body.userId());}
}