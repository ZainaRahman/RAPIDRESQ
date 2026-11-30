package com.rapidresq.citizen.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.data.jpa.domain.Specification;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.citizen.dto.IncidentSearchCriteria;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.rescueteam.entity.Assignment;

import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;

/**
 * Translates search criteria and the caller's visibility scope into a database query, so filtering,
 * sorting and pagination all happen in PostgreSQL rather than in the browser.
 */
public final class IncidentSpecifications {

    private static final Pattern REFERENCE = Pattern.compile("^(?:RR-?)?0*(\\d{1,12})$", Pattern.CASE_INSENSITIVE);

    private IncidentSpecifications() {
    }

    public static Specification<Incident> matching(IncidentSearchCriteria c) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (c.q() != null && !c.q().isBlank()) {
                String text = c.q().trim();
                String like = "%" + text.toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
                List<Predicate> any = new ArrayList<>();
                any.add(cb.like(cb.lower(root.get("title")), like, '\\'));
                any.add(cb.like(cb.lower(root.get("address")), like, '\\'));
                any.add(cb.like(cb.lower(root.get("description")), like, '\\'));
                Matcher m = REFERENCE.matcher(text);
                if (m.matches()) {
                    any.add(cb.equal(root.get("id"), Long.valueOf(m.group(1))));
                }
                predicates.add(cb.or(any.toArray(Predicate[]::new)));
            }
            if (c.categories() != null && !c.categories().isEmpty()) {
                predicates.add(root.get("category").in(c.categories()));
            }
            if (c.statuses() != null && !c.statuses().isEmpty()) {
                predicates.add(root.get("status").in(c.statuses()));
            }
            if (c.priorities() != null && !c.priorities().isEmpty()) {
                predicates.add(root.get("priority").in(c.priorities()));
            }
            if (c.teamId() != null) {
                predicates.add(cb.equal(root.get("assignedTeam").get("id"), c.teamId()));
            }
            if (c.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), c.from()));
            }
            if (c.to() != null) {
                predicates.add(cb.lessThan(root.get("createdAt"), c.to()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    /**
     * Citizens see only their own reports; rescue teams only incidents their team has been assigned to;
     * operators and administrators see everything.
     */
    public static Specification<Incident> visibleTo(UserPrincipal principal) {
        return (root, query, cb) -> {
            if (principal.isStaff()) {
                return cb.conjunction();
            }
            if (principal.role() == Role.CITIZEN) {
                return cb.equal(root.get("reporter").get("id"), principal.id());
            }
            if (principal.role() == Role.RESCUE_TEAM && principal.teamId() != null) {
                Subquery<Long> sub = query.subquery(Long.class);
                var assignment = sub.from(Assignment.class);
                sub.select(assignment.get("id")).where(
                        cb.equal(assignment.get("incident"), root),
                        cb.equal(assignment.get("team").get("id"), principal.teamId()));
                return cb.exists(sub);
            }
            return cb.disjunction();
        };
    }
}
