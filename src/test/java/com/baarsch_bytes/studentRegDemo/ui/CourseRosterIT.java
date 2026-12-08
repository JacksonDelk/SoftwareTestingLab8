package com.baarsch_bytes.studentRegDemo.ui;

import com.baarsch_bytes.studentRegDemo.ui.pages.CourseListPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Adding courses and changing rosters on the Courses page. */
class CourseRosterIT extends UiTestBase {

    private final ApiSetup api = new ApiSetup(BASE_URL);
    private CourseListPage page;

    @BeforeEach
    void openPage() {
        page = new CourseListPage(driver, wait, BASE_URL);
    }

    @Test
    @DisplayName("A new course appears with its details, and the form is cleared")
    void addedCourseAppearsAndFormClears() {
        String name = unique("Compilers");
        page.open();

        page.submitNewCourse(name, "12", "25", "B2");
        long id = page.waitForCourseNamed(name);

        assertEquals("12", page.cell("instructor", id));
        assertEquals("25", page.cell("max-size", id));
        assertEquals("B2", page.cell("room", id));
        page.waitForEmptyForm();
    }

    @Test
    @DisplayName("Enrolling a student in a course (not the first one listed) adds them to that course")
    void enrollInTheChosenCourse() {
        api.createCourse(unique("Decoy"), 1, 10, "D1");
        long course = api.createCourse(unique("Target"), 1, 10, "T1");
        long student = api.createStudent(unique("Enrollee"), "CS", 3.3);
        page.open();

        page.enroll(course, student);

        page.waitForEnrolledCount(course, 1);
    }

    @Test
    @DisplayName("Removing a student updates the roster on screen")
    void removeStudentUpdatesRoster() {
        long course = api.createCourse(unique("Leaving"), 1, 10, "L1");
        long student = api.createStudent(unique("Leaver"), "CS", 3.3);
        api.enroll(course, student);
        page.open();
        page.waitForEnrolledCount(course, 1);

        page.removeStudent(course, student);

        page.waitForEnrolledCount(course, 0);
    }
}
