package com.example.flowablepractice.config;

import org.flowable.idm.api.Group;
import org.flowable.idm.api.IdmIdentityService;
import org.flowable.idm.api.Privilege;
import org.flowable.idm.api.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Seeds demo users, groups and Flowable UI privileges into the IDM tables.
 * Because the IDM tables are shared with the Flowable UI container, these users can log in to the Task app.
 */
@Component
public class IdentityInitializer implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(IdentityInitializer.class);

    static final List<String> UI_PRIVILEGES = List.of("access-task", "access-modeler", "access-admin", "access-idm", "access-rest-api");

    private static final Map<String, String> GROUPS = Map.of(
            "employees", "Employees",
            "managers", "Managers",
            "underwriters", "Underwriters",
            "hr", "Human Resources",
            "warehouse", "Warehouse",
            "adjusters", "Claim Adjusters",
            "sales", "Sales");

    private record DemoUser(String id, String firstName, String lastName, List<String> groups, List<String> privileges) {
    }

    private static final List<DemoUser> USERS = List.of(
            new DemoUser("john", "John", "Employee", List.of("employees"), List.of("access-task")),
            new DemoUser("mary", "Mary", "Manager", List.of("employees", "managers", "hr"), List.of("access-task", "access-modeler")),
            new DemoUser("sam", "Sam", "Underwriter", List.of("employees", "underwriters"), List.of("access-task")),
            new DemoUser("will", "Will", "Warehouse", List.of("employees", "warehouse"), List.of("access-task")),
            new DemoUser("kate", "Kate", "Adjuster", List.of("employees", "adjusters"), List.of("access-task")),
            new DemoUser("steve", "Steve", "Sales", List.of("employees", "sales"), List.of("access-task")));

    private final IdmIdentityService identityService;
    private final AppProperties appProperties;

    public IdentityInitializer(IdmIdentityService identityService, AppProperties appProperties) {
        this.identityService = identityService;
        this.appProperties = appProperties;
    }

    @Override
    public void run(ApplicationArguments args) {
        GROUPS.forEach(this::ensureGroup);
        UI_PRIVILEGES.forEach(this::ensurePrivilege);
        USERS.forEach(this::ensureUser);
        LOGGER.info("Demo identities ready: users={}, groups={}", USERS.stream().map(DemoUser::id).toList(), GROUPS.keySet());
    }

    private void ensureGroup(String id, String name) {
        if (identityService.createGroupQuery().groupId(id).count() == 0) {
            Group group = identityService.newGroup(id);
            group.setName(name);
            group.setType("assignment");
            identityService.saveGroup(group);
        }
    }

    private Privilege ensurePrivilege(String name) {
        Privilege privilege = identityService.createPrivilegeQuery().privilegeName(name).singleResult();
        return privilege != null ? privilege : identityService.createPrivilege(name);
    }

    private void ensureUser(DemoUser demoUser) {
        if (identityService.createUserQuery().userId(demoUser.id()).count() > 0) {
            return;
        }
        User user = identityService.newUser(demoUser.id());
        user.setFirstName(demoUser.firstName());
        user.setLastName(demoUser.lastName());
        user.setDisplayName(demoUser.firstName() + " " + demoUser.lastName());
        user.setEmail(demoUser.id() + "@example.com");
        user.setPassword(appProperties.getDemoUserPassword());
        identityService.saveUser(user);
        demoUser.groups().forEach(groupId -> identityService.createMembership(demoUser.id(), groupId));
        demoUser.privileges().forEach(name -> identityService.addUserPrivilegeMapping(ensurePrivilege(name).getId(), demoUser.id()));
    }
}
