package edu.gatech.cs3300.pantrypilot.household;
import java.math.BigDecimal; import java.util.*;
import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional;
import edu.gatech.cs3300.pantrypilot.common.ApiException;
@Service public class ShoppingItemService {
 public record Item(UUID id,String name,BigDecimal quantity,String unit,UUID assignedUserId,String assignedName,boolean purchased,Long version,java.time.Instant createdAt,java.time.Instant updatedAt){}
 private final ShoppingItemRepository items; private final HouseholdService households; private final HouseholdMemberRepository members;
 public ShoppingItemService(ShoppingItemRepository items,HouseholdService households,HouseholdMemberRepository members){this.items=items;this.households=households;this.members=members;}
 @Transactional(readOnly=true) public List<Item> list(UUID userId){UUID h=households.requireHouseholdId(userId); return items.findByHouseholdIdOrderByCreatedAtAsc(h).stream().map(this::response).toList();}
 @Transactional public Item create(UUID userId,String name,BigDecimal quantity,String unit){UUID h=households.requireHouseholdId(userId); if(name==null||name.trim().isBlank()||quantity==null||quantity.signum()<=0||unit==null||unit.trim().isBlank())throw ApiException.badRequest("Shopping item needs a name, positive quantity, and unit."); return response(items.save(new ShoppingItem(h,name.trim(),quantity,unit.trim())));}
 @Transactional public Item assign(UUID userId,UUID itemId,UUID assignee){UUID h=households.requireHouseholdId(userId); ShoppingItem item=items.findByIdAndHouseholdId(itemId,h).orElseThrow(()->ApiException.notFound("Shopping item not found.")); if(assignee==null)item.unassign(); else {members.findByHouseholdIdAndUserId(h,assignee).orElseThrow(()->ApiException.badRequest("Assignee must be a member of this household.")); item.assign(assignee);} return response(item);}
 private Item response(ShoppingItem item){String name=item.getAssignedUserId()==null?null:households.displayNames(List.of(item.getAssignedUserId())).get(item.getAssignedUserId()); return new Item(item.getId(),item.getName(),item.getQuantity(),item.getUnit(),item.getAssignedUserId(),name,item.isPurchased(),item.getVersion(),item.getCreatedAt(),item.getUpdatedAt());}
}