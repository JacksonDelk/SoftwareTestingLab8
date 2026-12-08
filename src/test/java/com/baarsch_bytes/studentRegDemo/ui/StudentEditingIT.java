package com.baarsch_bytes.studentRegDemo.ui;

import com.baarsch_bytes.studentRegDemo.ui.pages.StudentListPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Editing and deleting students. Data is created through the API, then changed through the UI. */
class StudentEditingIT extends UiTestBase {

    private final ApiSetup api = new ApiSetup(BASE_URL);
    private StudentListPage page;

    @BeforeEach
    void openPage() {
        page = new StudentListPage(driver, wait, BASE_URL);
    }

    @Test
    @DisplayName("Saving an edit changes the student, and the change survives a reload")
    void savedEditIsStored() {
        long id = api.createStudent(unique("Edit Me"), "History", 3.1);
        page.open();
        page.nameOfOrWait(id);

        page.startEditing(id, "Philosophy");
        page.saveEdit(id, "Philosophy");

        page.reload();
        assertEquals("Philosophy", page.majorOf(id));
    }

    @Test
    @DisplayName("Cancelling an edit leaves the student unchanged")
    void cancelledEditIsNotStored() {
        long id = api.createStudent(unique("Keep Me"), "History", 3.1);
        page.open();
        page.nameOfOrWait(id);

        page.startEditing(id, "Should Not Save");
        page.cancelEdit();

        page.reload();
        assertEquals("History", page.majorOf(id));
    }

    @Test
    @DisplayName("Delete removes the student whose button was clicked, and no one else")
    void deleteRemovesOnlyThatStudent() {
        long first = api.createStudent(unique("Stays"), "Art", 2.5);
        long second = api.createStudent(unique("Goes"), "Art", 2.5);
        page.open();
        page.nameOfOrWait(second);

        page.delete(second);

        page.reload();
        assertFalse(page.hasStudent(second), "deleted student is still listed after a reload");
        assertTrue(page.hasStudent(first), "a different student was deleted");
    }
}
