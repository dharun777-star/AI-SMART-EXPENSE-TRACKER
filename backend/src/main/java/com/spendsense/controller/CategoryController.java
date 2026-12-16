package com.spendsense.controller;

import com.spendsense.dto.TransactionDtos.CategoryResponse;
import com.spendsense.entity.User;
import com.spendsense.repository.CategoryRepository;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryRepository categoryRepository;
    private final CurrentUserHelper currentUserHelper;

    public CategoryController(CategoryRepository categoryRepository, CurrentUserHelper currentUserHelper) {
        this.categoryRepository = categoryRepository;
        this.currentUserHelper = currentUserHelper;
    }

    @GetMapping
    public ResponseEntity<List<CategoryResponse>> listCategories() {
        User user = currentUserHelper.getAuthenticatedUser();
        List<CategoryResponse> categories = categoryRepository.findAllAvailableForUser(user.getId())
                .stream()
                .map(c -> new CategoryResponse(c.getId(), c.getName(), c.getType(), c.getIcon(), c.getColor(), c.isEssential()))
                .toList();
        return ResponseEntity.ok(categories);
    }
}
