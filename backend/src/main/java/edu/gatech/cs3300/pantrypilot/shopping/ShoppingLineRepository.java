package edu.gatech.cs3300.pantrypilot.shopping;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ShoppingLineRepository extends JpaRepository<ShoppingLine, UUID> {

	List<ShoppingLine> findByListIdOrderByPositionAsc(UUID listId);

	long countByListId(UUID listId);

}
