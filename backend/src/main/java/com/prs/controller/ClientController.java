package com.prs.controller;

import com.prs.dto.ClientDetailDto;
import com.prs.dto.ClientDetailDto.ClientProjectSummaryDto;
import com.prs.dto.ClientDto;
import com.prs.service.ClientService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/clients")
@RequiredArgsConstructor

public class ClientController {
    private final ClientService clientService;

    @GetMapping
    @PreAuthorize("@apiScope.has('clients:read', 'clients:write', 'projects:read')")
    public List<ClientDto> getAllClients() {
        return clientService.getAllClients();
    }

    @GetMapping("/{id}")
    @PreAuthorize("@apiScope.has('clients:read', 'clients:write', 'projects:read')")
    public ClientDto getClientById(@PathVariable Long id) {
        return clientService.getClientById(id);
    }

    @GetMapping("/{id}/details")
    @PreAuthorize("@apiScope.has('clients:read', 'clients:write', 'projects:read')")
    public ClientDetailDto getClientDetails(@PathVariable Long id) {
        return clientService.getClientDetails(id);
    }

    @GetMapping("/{id}/projects")
    @PreAuthorize("@apiScope.has('clients:read', 'clients:write', 'projects:read')")
    public List<ClientProjectSummaryDto> getClientProjects(@PathVariable Long id) {
        return clientService.getClientProjects(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'API_CLIENT') and @apiScope.has('clients:write')")
    public ClientDto createClient(@Valid @RequestBody ClientDto clientDto) {
        return clientService.createClient(clientDto);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'API_CLIENT') and @apiScope.has('clients:write')")
    public ClientDto updateClient(@PathVariable Long id, @Valid @RequestBody ClientDto clientDto) {
        return clientService.updateClient(id, clientDto);
    }

    @PutMapping("/{id}/archive")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'API_CLIENT') and @apiScope.has('clients:write')")
    public ClientDto archiveClient(@PathVariable Long id) {
        return clientService.archiveClient(id);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZATION_OWNER', 'ORGANIZATION_ADMIN', 'PROJECT_MANAGER', 'API_CLIENT') and @apiScope.has('clients:write')")
    public ResponseEntity<?> deleteClient(@PathVariable Long id) {
        clientService.deleteClient(id);
        return ResponseEntity.ok().build();
    }
}
