package com.courseshare.backend.controller;

import com.courseshare.backend.dto.ApiResponse;
import com.courseshare.backend.entity.College;
import com.courseshare.backend.repository.CollegeRepository;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/colleges")
public class CollegeController {

    private final CollegeRepository collegeRepository;

    public CollegeController(CollegeRepository collegeRepository) {
        this.collegeRepository = collegeRepository;
    }

    @GetMapping
    public ApiResponse<List<College>> list() {
        return ApiResponse.ok(collegeRepository.findAll());
    }

    @GetMapping("/{id}")
    public ApiResponse<College> get(@PathVariable Long id) {
        return ApiResponse.ok(collegeRepository.findById(id).orElse(null));
    }
}
