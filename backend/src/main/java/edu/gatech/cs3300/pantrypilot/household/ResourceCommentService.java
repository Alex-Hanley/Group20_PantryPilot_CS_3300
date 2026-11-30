package edu.gatech.cs3300.pantrypilot.household;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import edu.gatech.cs3300.pantrypilot.common.ApiException;
@Service
public class ResourceCommentService {
    public record Comment(UUID id, UUID authorUserId, String authorName, String resourceType, UUID resourceId, String body, java.time.Instant createdAt, java.time.Instant updatedAt) { }
    private final ResourceCommentRepository comments; private final HouseholdService households;
    public ResourceCommentService(ResourceCommentRepository comments, HouseholdService households) { this.comments = comments; this.households = households; }
    @Transactional(readOnly = true)
    public List<Comment> list(UUID userId, String type, UUID resourceId) {
        UUID householdId = households.requireHouseholdId(userId); String normalized = normalizeType(type);
        var names = households.displayNames(comments.findByHouseholdIdAndResourceTypeAndResourceIdOrderByCreatedAtAsc(householdId, normalized, resourceId).stream().map(ResourceComment::getAuthorUserId).distinct().toList());
        return comments.findByHouseholdIdAndResourceTypeAndResourceIdOrderByCreatedAtAsc(householdId, normalized, resourceId).stream().map(c -> new Comment(c.getId(), c.getAuthorUserId(), names.get(c.getAuthorUserId()), c.getResourceType(), c.getResourceId(), c.getBody(), c.getCreatedAt(), c.getUpdatedAt())).toList();
    }
    @Transactional
    public Comment add(UUID userId, String type, UUID resourceId, String body) {
        UUID householdId = households.requireHouseholdId(userId); String normalized = normalizeType(type); String text = body == null ? "" : body.trim();
        if (text.isBlank() || text.length() > 1000) throw ApiException.badRequest("Comment must contain 1 to 1000 characters.");
        ResourceComment saved = comments.save(new ResourceComment(householdId, userId, normalized, resourceId, text));
        return new Comment(saved.getId(), userId, households.displayNames(List.of(userId)).get(userId), normalized, resourceId, text, saved.getCreatedAt(), saved.getUpdatedAt());
    }
    @Transactional
    public void delete(UUID userId, UUID id) {
        UUID householdId = households.requireHouseholdId(userId); ResourceComment comment = comments.findById(id).filter(c -> c.getHouseholdId().equals(householdId)).orElseThrow(() -> ApiException.notFound("Comment not found."));
        if (!comment.getAuthorUserId().equals(userId)) throw ApiException.forbidden("Only the comment author can remove this comment."); comments.delete(comment);
    }
    private static String normalizeType(String type) { try { return java.lang.Enum.valueOf(CommentResource.class, type.trim().toUpperCase()).name(); } catch (Exception e) { throw ApiException.badRequest("Resource type must be MEAL_PLAN or SHOPPING_LIST."); } }
    private enum CommentResource { MEAL_PLAN, SHOPPING_LIST }
}