package com.testmgmt.controller;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.testmgmt.dto.response.ResponseDTOs.ApiResponse;
import com.testmgmt.entity.RepositoryModule;
import com.testmgmt.entity.RepositoryNode;
import com.testmgmt.entity.RepositoryNodeDocument;
import com.testmgmt.entity.User;
import com.testmgmt.service.RepositoryModuleService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@RestController
@RequestMapping("/api/v1/repository-modules")
@RequiredArgsConstructor
@Slf4j
public class RepositoryModuleController {

    private final RepositoryModuleService repositoryModuleService;

    // ==================== MODULE ENDPOINTS ====================

    @GetMapping("/tree")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getModuleTree() {
        Map<String, Object> tree = repositoryModuleService.getModuleTree();
        return ResponseEntity.ok(ApiResponse.success(tree));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<?>> getAllModules() {
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.getAllModules()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<?>> getModuleById(@PathVariable UUID id) {
        return repositoryModuleService.getModuleById(id)
                .<ResponseEntity<ApiResponse<?>>>map(module -> ResponseEntity.ok(ApiResponse.success(module)))
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RepositoryModule>> createModule(@RequestBody Map<String, String> request) {
        RepositoryModule module = repositoryModuleService.createModule(
                request.get("name"),
                request.get("description"),
                request.get("icon"),
                request.get("color")
        );
        return ResponseEntity.ok(ApiResponse.success(module));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<RepositoryModule>> updateModule(
            @PathVariable UUID id,
            @RequestBody Map<String, String> request) {
        RepositoryModule module = repositoryModuleService.updateModule(
                id,
                request.get("name"),
                request.get("description"),
                request.get("icon"),
                request.get("color")
        );
        return ResponseEntity.ok(ApiResponse.success(module));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteModule(@PathVariable UUID id) {
        repositoryModuleService.deleteModule(id);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    // ==================== NODE ENDPOINTS ====================

    @GetMapping("/{moduleId}/nodes")
    public ResponseEntity<ApiResponse<?>> getRootNodes(@PathVariable UUID moduleId) {
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.getRootNodes(moduleId)));
    }

    @GetMapping("/nodes/{nodeId}/children")
    public ResponseEntity<ApiResponse<?>> getChildNodes(@PathVariable UUID nodeId) {
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.getChildNodes(nodeId)));
    }

    @PostMapping("/nodes")
    public ResponseEntity<ApiResponse<RepositoryNode>> createNode(@RequestBody Map<String, Object> request) {
        UUID moduleId = UUID.fromString((String) request.get("moduleId"));
        UUID parentId = request.get("parentId") != null 
                ? UUID.fromString((String) request.get("parentId")) 
                : null;
        String name = (String) request.get("name");
        String description = (String) request.get("description");
        String icon = (String) request.get("icon");
        String nodeType = (String) request.get("nodeType");
        boolean allowAddNew = request.get("allowAddNew") != null 
                ? (Boolean) request.get("allowAddNew") 
                : false;

        RepositoryNode node = repositoryModuleService.createNode(
                moduleId, parentId, name, description, icon, nodeType, allowAddNew);
        return ResponseEntity.ok(ApiResponse.success(node));
    }

    @PutMapping("/nodes/{nodeId}")
    public ResponseEntity<ApiResponse<RepositoryNode>> updateNode(
            @PathVariable UUID nodeId,
            @RequestBody Map<String, Object> request) {
        String name = (String) request.get("name");
        String description = (String) request.get("description");
        String icon = (String) request.get("icon");
        boolean allowAddNew = request.get("allowAddNew") != null 
                ? (Boolean) request.get("allowAddNew") 
                : false;

        RepositoryNode node = repositoryModuleService.updateNode(nodeId, name, description, icon, allowAddNew);
        return ResponseEntity.ok(ApiResponse.success(node));
    }

    @DeleteMapping("/nodes/{nodeId}")
    public ResponseEntity<ApiResponse<Void>> deleteNode(@PathVariable UUID nodeId) {
        repositoryModuleService.deleteNode(nodeId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    // ==================== DOCUMENT ENDPOINTS ====================

    @GetMapping("/nodes/{nodeId}/documents")
    public ResponseEntity<ApiResponse<?>> getDocuments(@PathVariable String nodeId) {
        UUID uuid = parseUuidOrNull(nodeId);
        if (uuid == null) {
            // Not a persisted node (e.g. default template slug) — return empty list gracefully
            return ResponseEntity.ok(ApiResponse.success(java.util.Collections.emptyList()));
        }
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.getDocuments(uuid)));
    }

    @PostMapping("/nodes/{nodeId}/documents")
    public ResponseEntity<ApiResponse<RepositoryNodeDocument>> uploadDocument(
            @PathVariable UUID nodeId,
            @RequestParam(required = false) UUID projectId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String relativePath,
            @AuthenticationPrincipal User user) {
        try {
            RepositoryNodeDocument document = repositoryModuleService.uploadDocument(
                    nodeId, projectId, file, description, relativePath, user);
            return ResponseEntity.ok(ApiResponse.success(document));
        } catch (Exception e) {
            log.error("Error uploading document", e);
            return ResponseEntity.badRequest().body(ApiResponse.error("Failed to upload document: " + e.getMessage()));
        }
    }

    @PutMapping("/documents/{documentId}/archive")
    public ResponseEntity<ApiResponse<Void>> archiveDocument(@PathVariable UUID documentId) {
        repositoryModuleService.archiveDocument(documentId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @DeleteMapping("/documents/{documentId}")
    public ResponseEntity<ApiResponse<Void>> deleteDocument(@PathVariable UUID documentId) {
        repositoryModuleService.deleteDocument(documentId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    // ==================== CONFLUENCE LIVING PAGE ENDPOINTS ====================

    @GetMapping("/nodes/{nodeId}/page")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getPage(
            @PathVariable String nodeId,
            org.springframework.security.core.Authentication auth) {
        String username = auth != null ? auth.getName() : "Anonymous";
        UUID uuid = parseUuidOrNull(nodeId);
        if (uuid == null) {
            // Not a persisted node (e.g. default template slug) — return a clean template page
            return ResponseEntity.ok(ApiResponse.success(buildTemplatePage(nodeId, username)));
        }
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.getPage(uuid, username)));
    }

    @PutMapping("/nodes/{nodeId}/page")
    public ResponseEntity<ApiResponse<Map<String, Object>>> savePage(
            @PathVariable UUID nodeId,
            @RequestBody Map<String, Object> pageData,
            org.springframework.security.core.Authentication auth) {
        String username = auth != null ? auth.getName() : "Anonymous";
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.savePage(nodeId, pageData, username)));
    }

    @GetMapping("/nodes/{nodeId}/versions")
    public ResponseEntity<ApiResponse<?>> getVersions(@PathVariable UUID nodeId) {
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.getPageVersions(nodeId)));
    }

    @PostMapping("/nodes/{nodeId}/restore-version")
    public ResponseEntity<ApiResponse<Map<String, Object>>> restoreVersion(
            @PathVariable UUID nodeId,
            @RequestParam int version,
            org.springframework.security.core.Authentication auth) {
        String username = auth != null ? auth.getName() : "Anonymous";
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.restorePageVersion(nodeId, version, username)));
    }

    @GetMapping("/nodes/{nodeId}/comments")
    public ResponseEntity<ApiResponse<?>> getComments(@PathVariable String nodeId) {
        UUID uuid = parseUuidOrNull(nodeId);
        if (uuid == null) {
            // Not a persisted node (e.g. default template slug) — return empty list gracefully
            return ResponseEntity.ok(ApiResponse.success(java.util.Collections.emptyList()));
        }
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.getPageComments(uuid)));
    }

    @PostMapping("/nodes/{nodeId}/comments")
    public ResponseEntity<ApiResponse<Map<String, Object>>> addComment(
            @PathVariable UUID nodeId,
            @RequestBody Map<String, String> body,
            org.springframework.security.core.Authentication auth) {
        String username = auth != null ? auth.getName() : "Anonymous";
        String role = auth != null && !auth.getAuthorities().isEmpty()
                ? auth.getAuthorities().iterator().next().getAuthority().replace("ROLE_", "")
                : "TESTER";
        String text = body.get("text");
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.addPageComment(nodeId, text, username, role)));
    }

    @PostMapping("/nodes/{nodeId}/star")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> toggleStar(
            @PathVariable UUID nodeId,
            org.springframework.security.core.Authentication auth) {
        String username = auth != null ? auth.getName() : "Anonymous";
        boolean starred = repositoryModuleService.toggleStar(nodeId, username);
        return ResponseEntity.ok(ApiResponse.success(Map.of("starred", starred)));
    }

    @GetMapping("/stars")
    public ResponseEntity<ApiResponse<?>> getStars(org.springframework.security.core.Authentication auth) {
        String username = auth != null ? auth.getName() : "Anonymous";
        return ResponseEntity.ok(ApiResponse.success(repositoryModuleService.getUserStars(username)));
    }

    // ==================== SEED ENDPOINT (Admin only) ====================

    @PostMapping("/seed")
    public ResponseEntity<ApiResponse<String>> seedModules() {
        repositoryModuleService.seedDefaultModules();
        return ResponseEntity.ok(ApiResponse.success("Modules seeded successfully"));
    }

    // ==================== HELPERS ====================

    /**
     * Safely parse a node identifier as a UUID. Returns null when the identifier
     * is not a valid UUID (e.g. a front-end default template slug such as
     * "agilic-term-plans"), allowing callers to respond gracefully instead of
     * throwing and returning HTTP 500.
     */
    private UUID parseUuidOrNull(String value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Build a clean, in-memory template page for node identifiers that are not
     * backed by a persisted node (default template slugs). The page is not saved.
     */
    private Map<String, Object> buildTemplatePage(String nodeId, String username) {
        String title = toTitle(nodeId);
        Map<String, Object> page = new java.util.HashMap<>();
        page.put("nodeId", nodeId);
        page.put("title", title);
        page.put("description", "Documentation for " + title);
        page.put("tags", java.util.List.of("Documentation", "Overview"));
        page.put("version", 1);
        page.put("lastModifiedBy", username != null ? username : "System");
        page.put("lastModifiedAt", java.time.Instant.now().toString());
        page.put("isStarred", false);
        page.put("content", "# " + title + "\n\n"
                + "> ℹ️ **About this Page**  \n"
                + "> This page is part of the knowledge base in Test Genii.\n\n"
                + "## 📋 Overview\n"
                + "Add detailed documentation, technical specs, test scenarios, and guidelines here.\n\n"
                + "## 🚀 Objectives & Scope\n"
                + "- [ ] Define core functionalities\n"
                + "- [ ] Review requirement coverage\n"
                + "- [ ] Execute smoke and regression test suites\n");
        return page;
    }

    private String toTitle(String slug) {
        if (slug == null || slug.isBlank()) {
            return "Untitled";
        }
        String[] parts = slug.replace('_', '-').split("-");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
        }
        return sb.length() > 0 ? sb.toString() : slug;
    }
}
