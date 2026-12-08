package com.baarsch_bytes.studentRegDemo.validation;

import com.baarsch_bytes.studentRegDemo.model.Course;
import com.baarsch_bytes.studentRegDemo.model.Student;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

class CourseSizeValidatorTest {

    private final CourseSizeValidator validator = new CourseSizeValidator();

    private static Course courseWith(int enrolled, int maxSize) {
        Set<Student> roster = LongStream.rangeClosed(1, enrolled).mapToObj(i -> {
            Student s = new Student("S" + i, "M", 3.0);
            s.setId(i);
            return s;
        }).collect(Collectors.toCollection(HashSet::new));
        return new Course("C", 1L, maxSize, "R", roster);
    }

    @ParameterizedTest(name = "{0} students in a course of {1} -> valid: {2}")
    @CsvSource({"0, 1, true", "1, 1, true", "2, 3, true", "2, 1, false", "4, 3, false"})
    void aRosterIsValidOnlyUpToMaxSize(int enrolled, int maxSize, boolean valid) {
        assertThat(validator.isValid(courseWith(enrolled, maxSize), null)).isEqualTo(valid);
    }

    @Test
    void aMissingRosterCountsAsEmpty() {
        Course course = new Course("C", 1L, 1, "R", null);
        assertThat(validator.isValid(course, null)).isTrue();
    }

    @Test
    void aMissingCourseIsInvalid() {
        assertThat(validator.isValid(null, null)).isFalse();
    }
}
