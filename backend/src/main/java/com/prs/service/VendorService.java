package com.prs.service;

import com.prs.dto.VendorDto;
import com.prs.entity.Organization;
import com.prs.entity.Vendor;
import com.prs.repository.OrganizationRepository;
import com.prs.repository.VendorRepository;
import com.prs.tenant.TenantAuthorizationHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class VendorService {
    private final VendorRepository vendorRepository;
    private final OrganizationRepository organizationRepository;
    private final TenantAuthorizationHelper tenantAuthorizationHelper;

    public List<VendorDto> getAllVendors() {
        Optional<Long> authorizedTenant = tenantAuthorizationHelper.resolveAuthorizedTenantId();
        List<Vendor> vendors = authorizedTenant
                .map(vendorRepository::findByOrganizationId)
                .orElseGet(vendorRepository::findAll);
        return vendors.stream().map(this::mapToDto).collect(Collectors.toList());
    }

    public VendorDto getVendorById(Long id) {
        Vendor vendor = vendorRepository.findById(id).orElseThrow();
        validateTenantAccess(vendor);
        return mapToDto(vendor);
    }

    public VendorDto createVendor(VendorDto vendorDto) {
        Vendor vendor = new Vendor();
        BeanUtils.copyProperties(vendorDto, vendor, "id", "createdAt", "updatedAt");
        
        Organization org = tenantAuthorizationHelper.requireActiveOrganization();
        vendor.setOrganization(org);

        return mapToDto(vendorRepository.save(vendor));
    }

    public VendorDto updateVendor(Long id, VendorDto vendorDto) {
        Vendor vendor = vendorRepository.findById(id).orElseThrow();
        validateTenantAccess(vendor);
        BeanUtils.copyProperties(vendorDto, vendor, "id", "createdAt", "updatedAt", "organization");
        return mapToDto(vendorRepository.save(vendor));
    }

    public void deleteVendor(Long id) {
        Vendor vendor = vendorRepository.findById(id).orElseThrow();
        validateTenantAccess(vendor);
        vendorRepository.deleteById(id);
    }

    private void validateTenantAccess(Vendor vendor) {
        tenantAuthorizationHelper.assertEntityBelongsToActiveTenant(vendor.getOrganization(), "Vendor");
    }

    private VendorDto mapToDto(Vendor vendor) {
        VendorDto dto = new VendorDto();
        BeanUtils.copyProperties(vendor, dto);
        return dto;
    }
}
