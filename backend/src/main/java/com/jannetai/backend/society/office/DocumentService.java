package com.jannetai.backend.society.office;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.office.dto.OfficeDtos.DocumentResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.LinkResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** House rules, forms and accounts: for all residents, or only for the admin team. Guards and workers see none. */
@Service
public class DocumentService {

    private static final int MAX = 200;

    private final SocietyJdbc societyJdbc;
    private final OfficeFiles files;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;

    public DocumentService(SocietyJdbc societyJdbc, OfficeFiles files, SocietyAlerts alerts, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.files = files;
        this.alerts = alerts;
        this.audit = audit;
    }

    public List<DocumentResponse> list() {
        boolean team = team(reader());
        return societyJdbc.current().query("SELECT d.public_id, d.title, d.for_committee, d.is_pdf, d.created_at, "
                        + "(SELECT COUNT(*) FROM document_reads r WHERE r.document_id = d.document_id) AS readers "
                        + "FROM society_documents d WHERE d.removed_at IS NULL " + (team ? "" : "AND d.for_committee = 0 ")
                        + "ORDER BY d.created_at DESC",
                (rs, i) -> new DocumentResponse(rs.getString("public_id"), rs.getString("title"), rs.getBoolean("for_committee"),
                        rs.getBoolean("is_pdf"), rs.getTimestamp("created_at").toLocalDateTime(),
                        team ? rs.getInt("readers") : 0));
    }

    public List<DocumentResponse> add(String title, boolean forCommittee, boolean tell, MultipartFile file) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        String name = GateRules.optional(title, 80, "Name");
        if (name == null) {
            throw new IllegalArgumentException("Write the name of the document");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Add a PDF or a photo");
        }
        if (list().size() >= MAX) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "At most " + MAX + " documents. Remove an old one first");
        }
        String id = UUID.randomUUID().toString();
        OfficeFiles.Stored stored = files.store(file, "society/" + society.publicId() + "/documents/" + id);
        societyJdbc.current().update("INSERT INTO society_documents (public_id, title, for_committee, file_key, is_pdf, "
                        + "added_by_user_id, created_at) VALUES (:id, :title, :committee, :key, :pdf, :user, :now)",
                new MapSqlParameterSource("id", id).addValue("title", name).addValue("committee", forCommittee)
                        .addValue("key", stored.key()).addValue("pdf", stored.pdf()).addValue("user", society.userId())
                        .addValue("now", LocalDateTime.now()));
        audit.record("DOCUMENT_ADDED", "DOCUMENT", id, name);
        if (tell) {
            alerts.alertRoles(society.societyId(), forCommittee ? SocietyRole.TEAM : EnumSet.of(SocietyRole.OWNER,
                            SocietyRole.CO_OWNER, SocietyRole.TENANT, SocietyRole.FAMILY), society.userId(),
                    society.name() + ": new document", name);
        }
        return list();
    }

    public List<DocumentResponse> remove(String documentId) {
        SocietyPermissions.requireAdmin();
        String title = (String) find(documentId, true).get("title");
        societyJdbc.current().update("UPDATE society_documents SET removed_at = :now WHERE public_id = :id",
                new MapSqlParameterSource("id", documentId).addValue("now", LocalDateTime.now()));
        audit.record("DOCUMENT_REMOVED", "DOCUMENT", documentId, title);
        return list();
    }

    /** A link for a few minutes; opening it counts the person as a reader. */
    public LinkResponse open(String documentId) {
        CurrentSociety society = reader();
        Map<String, Object> document = find(documentId, team(society));
        societyJdbc.current().update("INSERT IGNORE INTO document_reads (document_id, user_id) VALUES (:d, :u)",
                new MapSqlParameterSource("d", document.get("document_id")).addValue("u", society.userId()));
        return new LinkResponse(files.url((String) document.get("file_key")));
    }

    private Map<String, Object> find(String documentId, boolean team) {
        return societyJdbc.current().queryForList("SELECT document_id, title, file_key FROM society_documents "
                        + "WHERE public_id = :id AND removed_at IS NULL" + (team ? "" : " AND for_committee = 0"),
                Map.of("id", documentId)).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
    }

    static boolean team(CurrentSociety society) {
        return !Collections.disjoint(society.roles(), SocietyRole.TEAM);
    }

    /** Residents and the admin team. */
    static CurrentSociety reader() {
        CurrentSociety society = SocietyContext.require();
        if (!team(society) && society.roles().stream().noneMatch(SocietyRole::isResident)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only residents can see this");
        }
        return society;
    }
}
