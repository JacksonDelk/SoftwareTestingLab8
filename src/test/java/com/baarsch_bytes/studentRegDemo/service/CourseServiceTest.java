package com.baarsch_bytes.studentRegDemo.service;

import com.baarsch_bytes.studentRegDemo.dto.CourseRequest;
import com.baarsch_bytes.studentRegDemo.dto.CourseResponse;
import com.baarsch_bytes.studentRegDemo.exception.NullCourseException;
import com.baarsch_bytes.studentRegDemo.exception.NullStudentException;
import com.baarsch_bytes.studentRegDemo.exception.RosterConflictException;
import com.baarsch_bytes.studentRegDemo.model.Course;
import com.baarsch_bytes.studentRegDemo.model.Student;
import com.baarsch_bytes.studentRegDemo.repository.CourseRepository;
import com.baarsch_bytes.studentRegDemo.repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseServiceTest {

    @Mock
    CourseRepository courses;
    @Mock
    StudentRepository students;
    @InjectMocks
    CourseService service;

    private Student ada;
    private Student alan;

    @BeforeEach
    void setUp() {
        ada = student(1L, "Ada");
        alan = student(2L, "Alan");
    }

    private static Student student(long id, String name) {
        Student s = new Student(name, "CS", 3.5);
        s.setId(id);
        return s;
    }

    private static Course course(long id, int maxSize, Student... roster) {
        Course c = new Course("Testing", 7L, maxSize, "MCS 201", new HashSet<>(Set.of(roster)));
        c.setId(id);
        c.setEnrolledCount(roster.length);
        return c;
    }

    private void saveReturnsArgument() {
        when(courses.save(any(Course.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Nested
    @DisplayName("finding courses")
    class Finding {
        @Test
        void findAllWithoutInstructorReturnsEveryCourse() {
            when(courses.findAll()).thenReturn(List.of(course(1, 5), course(2, 5)));
            assertThat(service.findAll(null)).hasSize(2);
            verify(courses, never()).findByInstructor(any());
        }

        @Test
        void findAllWithInstructorFiltersByInstructor() {
            when(courses.findByInstructor(7L)).thenReturn(List.of(course(1, 5)));
            assertThat(service.findAll(7L)).extracting(CourseResponse::getId).containsExactly(1L);
        }

        @Test
        void findByIdMapsTheCourseToAResponse() {
            when(courses.findById(3L)).thenReturn(Optional.of(course(3, 2, ada)));

            CourseResponse response = service.findById(3);

            assertThat(response.getName()).isEqualTo("Testing");
            assertThat(response.getInstructor()).isEqualTo(7L);
            assertThat(response.getMaxSize()).isEqualTo(2);
            assertThat(response.getRoom()).isEqualTo("MCS 201");
            assertThat(response.getRoster()).containsExactly("Ada");
            assertThat(response.getStatus()).isEqualTo("OPEN");
        }

        @Test
        void aCourseAtCapacityIsReportedFull() {
            when(courses.findById(3L)).thenReturn(Optional.of(course(3, 1, ada)));
            assertThat(service.findById(3).getStatus()).isEqualTo("FULL");
        }

        @Test
        void findByIdOfAnUnknownCourseThrows() {
            when(courses.findById(99L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.findById(99)).isInstanceOf(NullCourseException.class);
        }
    }

    @Nested
    @DisplayName("creating, updating and deleting courses")
    class Writing {
        @Test
        void createCopiesTheRequestAndLooksUpTheRoster() {
            saveReturnsArgument();
            when(students.findAllById(Set.of(1L))).thenReturn(List.of(ada));

            CourseResponse response = service.create(new CourseRequest("Compilers", 4L, 10, "B2", Set.of(1L)));

            assertThat(response.getName()).isEqualTo("Compilers");
            assertThat(response.getRoster()).containsExactly("Ada");
        }

        @Test
        void createWithoutARosterLeavesItEmpty() {
            saveReturnsArgument();
            CourseResponse response = service.create(new CourseRequest("Compilers", 4L, 10, "B2", null));
            assertThat(response.getRoster()).isEmpty();
        }

        @Test
        void updateChangesAnExistingCourse() {
            saveReturnsArgument();
            when(courses.findById(3L)).thenReturn(Optional.of(course(3, 5)));

            CourseResponse response = service.update(3, new CourseRequest("Renamed", 4L, 8, "C3", null));

            assertThat(response.getId()).isEqualTo(3L);
            assertThat(response.getName()).isEqualTo("Renamed");
            assertThat(response.getMaxSize()).isEqualTo(8);
        }

        @Test
        void updateOfAnUnknownCourseThrows() {
            when(courses.findById(99L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.update(99, new CourseRequest()))
                    .isInstanceOf(NullCourseException.class);
        }

        @Test
        void deleteRemovesAnExistingCourse() {
            when(courses.existsById(3L)).thenReturn(true);
            service.delete(3);
            verify(courses).deleteById(3L);
        }

        @Test
        void deleteOfAnUnknownCourseThrows() {
            when(courses.existsById(99L)).thenReturn(false);
            assertThatThrownBy(() -> service.delete(99)).isInstanceOf(NullCourseException.class);
            verify(courses, never()).deleteById(any());
        }
    }

    @Nested
    @DisplayName("roster changes")
    class Roster {
        @Test
        void addStudentPutsTheStudentOnTheRosterAndCountsThem() {
            Course c = course(3, 5);
            when(courses.findById(3L)).thenReturn(Optional.of(c));
            when(students.findById(1L)).thenReturn(Optional.of(ada));

            assertThat(service.addStudent(3, 1)).isSameAs(ada);
            assertThat(c.getRoster()).containsExactly(ada);
            assertThat(c.getEnrolledCount()).isEqualTo(1);
            verify(courses).save(c);
        }

        @Test
        void addStudentToAnUnknownCourseThrows() {
            when(courses.findById(99L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.addStudent(99, 1)).isInstanceOf(NullCourseException.class);
        }

        @Test
        void addAnUnknownStudentThrows() {
            when(courses.findById(3L)).thenReturn(Optional.of(course(3, 5)));
            when(students.findById(99L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.addStudent(3, 99)).isInstanceOf(NullStudentException.class);
        }

        @Test
        void addStudentToACourseOverCapacityIsAConflict() {
            Course c = course(3, 1, ada, alan);
            when(courses.findById(3L)).thenReturn(Optional.of(c));
            when(students.findById(1L)).thenReturn(Optional.of(ada));
            assertThatThrownBy(() -> service.addStudent(3, 1)).isInstanceOf(RosterConflictException.class);
        }

        @Test
        @Tag("defect")
        @DisplayName("F-18: a full course rejects one more student")
        void addStudentToAFullCourseIsAConflict() {
            Course full = course(3, 1, ada);
            when(courses.findById(3L)).thenReturn(Optional.of(full));
            when(students.findById(2L)).thenReturn(Optional.of(alan));

            assertThatThrownBy(() -> service.addStudent(3, 2))
                    .isInstanceOf(RosterConflictException.class)
                    .hasMessage("Course is full");
        }

        @Test
        @Tag("defect")
        @DisplayName("F-16: adding a student who is already enrolled is a conflict")
        void addingTheSameStudentTwiceIsAConflict() {
            Course c = course(3, 5, ada);
            when(courses.findById(3L)).thenReturn(Optional.of(c));
            when(students.findById(1L)).thenReturn(Optional.of(ada));

            assertThatThrownBy(() -> service.addStudent(3, 1)).isInstanceOf(RosterConflictException.class);
            assertThat(c.getEnrolledCount()).isEqualTo(1);
        }

        @Test
        void removeStudentTakesThemOffTheRoster() {
            saveReturnsArgument();
            Course c = course(3, 5, ada, alan);
            when(courses.findById(3L)).thenReturn(Optional.of(c));
            when(students.findById(1L)).thenReturn(Optional.of(ada));

            CourseResponse response = service.removeStudent(3, 1);

            assertThat(response.getRoster()).containsExactly("Alan");
            assertThat(c.getEnrolledCount()).isEqualTo(1);
        }

        @Test
        void removeAStudentWhoIsNotEnrolledIsAConflict() {
            when(courses.findById(3L)).thenReturn(Optional.of(course(3, 5, alan)));
            when(students.findById(1L)).thenReturn(Optional.of(ada));
            assertThatThrownBy(() -> service.removeStudent(3, 1))
                    .isInstanceOf(RosterConflictException.class)
                    .hasMessage("Student not in that course");
        }

        @Test
        void removeAnUnknownStudentThrows() {
            when(courses.findById(3L)).thenReturn(Optional.of(course(3, 5)));
            when(students.findById(99L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.removeStudent(3, 99)).isInstanceOf(NullStudentException.class);
        }

        @Test
        void getEnrollmentReturnsTheCount() {
            when(courses.findById(3L)).thenReturn(Optional.of(course(3, 5, ada, alan)));
            assertThat(service.getEnrollment(3)).isEqualTo(2);
        }

        @Test
        void getEnrollmentOfAnUnknownCourseThrows() {
            when(courses.findById(99L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.getEnrollment(99)).isInstanceOf(NullCourseException.class);
        }
    }
}
