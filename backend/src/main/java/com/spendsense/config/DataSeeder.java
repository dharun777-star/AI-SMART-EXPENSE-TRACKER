package com.spendsense.config;

import com.spendsense.entity.Category;
import com.spendsense.repository.CategoryRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class DataSeeder implements CommandLineRunner {

    private final CategoryRepository categoryRepository;

    public DataSeeder(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Override
    public void run(String... args) {
        if (categoryRepository.findByUserIsNull().isEmpty()) {
            List<Category> defaults = List.of(
                    createDefault("Food", "EXPENSE", "utensils", "#f97316", true),
                    createDefault("Travel", "EXPENSE", "car", "#06b6d4", true),
                    createDefault("Shopping", "EXPENSE", "shopping-bag", "#ec4899", false),
                    createDefault("Education", "EXPENSE", "graduation-cap", "#8b5cf6", true),
                    createDefault("Entertainment", "EXPENSE", "film", "#a855f7", false),
                    createDefault("Healthcare", "EXPENSE", "heart-pulse", "#10b981", true),
                    createDefault("Bills", "EXPENSE", "receipt", "#3b82f6", true),
                    createDefault("Other", "EXPENSE", "circle-dot", "#64748b", false),
                    createDefault("Salary / Allowance", "INCOME", "wallet", "#22c55e", true)
            );
            categoryRepository.saveAll(defaults);
        }
    }

    private Category createDefault(String name, String type, String icon, String color, boolean essential) {
        Category c = new Category();
        c.setName(name);
        c.setType(type);
        c.setIcon(icon);
        c.setColor(color);
        c.setEssential(essential);
        return c;
    }
}
