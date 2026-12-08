package com.baarsch_bytes.studentRegDemo.model;

import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.assertj.core.api.Assertions.assertThat;

class StudentTest {

    @Test
    void aNewStudentHasNoCourses() {
        assertThat(new Student("Ada", "Math", 3.9).getCourses()).isEmpty();
    }

    @Test
    void addCourseWorksEvenAfterTheCoursesWereCleared() {
        Student ada = new Student("Ada", "Math", 3.9);
        ada.setCourses(null);
        assertThat(ada.getCourses()).isEmpty();

        ada.addCourse(new Course("Analysis", 1L, 10, "R1", new HashSet<>()));

        assertThat(ada.getCourses()).hasValueSatisfying(c -> assertThat(c).hasSize(1));
    }
}
