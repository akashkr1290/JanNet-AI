package com.jannetai.backend.society.living;

import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.living.LivingStore.ContactRow;
import com.jannetai.backend.society.living.dto.LivingDtos.ContactRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ContactResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/** Numbers everybody may call: gate, plumber, office. The Society Admin keeps the list. */
@Service
public class ContactService {

    static final int MAX = 40;

    private final SocietyJdbc societyJdbc;
    private final LivingStore store;
    private final SocietyAudit audit;

    public ContactService(SocietyJdbc societyJdbc, LivingStore store, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.audit = audit;
    }

    public List<ContactResponse> list() {
        SocietyContext.require();
        return store.contacts(societyJdbc.current()).stream()
                .map(c -> new ContactResponse(c.publicId(), c.name(), c.phone(), c.note())).toList();
    }

    public List<ContactResponse> add(ContactRequest request) {
        SocietyPermissions.requireAdmin();
        var db = societyJdbc.current();
        String name = GateRules.cleanName(request.name(), "Name");
        String phone = cleanNumber(request.phone());
        String note = GateRules.optional(request.note(), 80, "Note");
        if (store.contacts(db).size() >= MAX) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "At most " + MAX + " contacts. Remove one first");
        }
        String id = UUID.randomUUID().toString();
        store.insertContact(db, new ContactRow(id, name, phone, note));
        audit.record("CONTACT_ADDED", "CONTACT", id, name);
        return list();
    }

    public List<ContactResponse> remove(String contactId) {
        SocietyPermissions.requireAdmin();
        if (!store.deleteContact(societyJdbc.current(), contactId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Contact not found");
        }
        audit.record("CONTACT_REMOVED", "CONTACT", contactId, null);
        return list();
    }

    /** Mobile, landline or a short service number (101, 1906). */
    static String cleanNumber(String phone) {
        String clean = phone == null ? "" : phone.replaceAll("[\\s()-]", "");
        if (!clean.matches("^\\+?[0-9]{3,13}$")) {
            throw new IllegalArgumentException("Enter a phone number");
        }
        return clean;
    }
}
