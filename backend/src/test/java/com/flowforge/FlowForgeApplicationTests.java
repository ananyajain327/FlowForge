package com.flowforge;

import com.flowforge.department.Department;
import com.flowforge.department.DepartmentRepository;
import com.flowforge.organization.Organization;
import com.flowforge.organization.OrganizationRepository;
import com.flowforge.user.Role;
import com.flowforge.user.RoleName;
import com.flowforge.user.RoleRepository;
import com.flowforge.user.User;
import com.flowforge.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class FlowForgeApplicationTests {

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void contextLoadsAndSeedsDefaultRoles() {
        assertThat(roleRepository.findByName(RoleName.ADMIN)).isPresent();
        assertThat(roleRepository.findByName(RoleName.REQUESTER)).isPresent();
        assertThat(roleRepository.findByName(RoleName.APPROVER)).isPresent();
        assertThat(roleRepository.findByName(RoleName.MANAGER)).isPresent();
    }

    @Test
    void repositoriesPersistFoundationalEntitiesWithUuid() {
        Organization org = new Organization();
        org.setName("Test Institute");
        org.setSlug("test-institute");
        org = organizationRepository.saveAndFlush(org);
        assertThat(org.getId()).isNotNull();

        Department dept = new Department();
        dept.setOrganization(org);
        dept.setName("Computer Science");
        dept.setCode("CSE");
        dept = departmentRepository.saveAndFlush(dept);
        assertThat(dept.getId()).isNotNull();

        Role adminRole = roleRepository.findByName(RoleName.ADMIN).orElseThrow();
        User user = new User();
        user.setOrganization(org);
        user.setDepartment(dept);
        user.setFullName("Test Admin");
        user.setEmail("admin@test-institute.edu");
        user.setPasswordHash("placeholder-hash-for-entity-test");
        user.getRoles().add(adminRole);

        User savedUser = userRepository.saveAndFlush(user);
        assertThat(savedUser.getId()).isNotNull();
        assertThat(userRepository.findByEmailIgnoreCase("admin@test-institute.edu"))
            .isPresent()
            .get()
            .extracting(saved -> saved.getFullName())
            .isEqualTo("Test Admin");
    }
}
