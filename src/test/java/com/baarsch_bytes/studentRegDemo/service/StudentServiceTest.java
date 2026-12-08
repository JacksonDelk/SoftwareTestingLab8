package com.baarsch_bytes.studentRegDemo.service;

import com.baarsch_bytes.studentRegDemo.dto.StudentRequest;
import com.baarsch_bytes.studentRegDemo.dto.StudentResponse;
import com.baarsch_bytes.studentRegDemo.exception.NullStudentException;
import com.baarsch_bytes.studentRegDemo.model.Course;
import com.baarsch_bytes.studentRegDemo.model.Student;
import com.baarsch_bytes.studentRegDemo.repository.CourseRepository;
import com.baarsch_bytes.studentRegDemo.repository.StudentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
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
class StudentServiceTest {

    @Mock
    StudentRepository students;
    @Mock
    CourseRepository courses;
    @InjectMocks
    StudentService service;

    private static Student student(long id, String name, String major, double gpa) {
        Student s = new Student(name, major, gpa);
        s.setId(id);
        return s;
    }

    private static Course course(long id, String name) {
        Course c = new Course(name, 1L, 10, "R1", new HashSet<>());
        c.setId(id);
        return c;
    }

    @Test
    void findAllWithoutMajorReturnsEveryStudent() {
        when(students.findAll()).thenReturn(List.of(student(1, "Ada", "Math", 3.9), student(2, "Alan", "CS", 4.0)));
        assertThat(service.findAll(null)).extracting(StudentResponse::getName).containsExactly("Ada", "Alan");
        verify(students, never()).findByMajor(any());
    }

    @Test
    void findAllWithMajorFiltersByMajor() {
        when(students.findByMajor("CS")).thenReturn(List.of(student(2, "Alan", "CS", 4.0)));
        assertThat(service.findAll("CS")).extracting(StudentResponse::getId).containsExactly(2L);
    }

    @Test
    void findByIdMapsTheStudentAndTheirCourseNames() {
        Student ada = student(1, "Ada", "Math", 3.9);
        ada.addCourse(course(5, "Analysis"));
        when(students.findById(1L)).thenReturn(Optional.of(ada));

        StudentResponse response = service.findById(1);

        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getMajor()).isEqualTo("Math");
        assertThat(response.getGpa()).isEqualTo(3.9);
        assertThat(response.getCourses()).containsExactly("Analysis");
    }

    @Test
    void aStudentWithNoCoursesHasAnEmptyCourseList() {
        when(students.findById(1L)).thenReturn(Optional.of(student(1, "Ada", "Math", 3.9)));
        assertThat(service.findById(1).getCourses()).isEmpty();
    }

    @Test
    @Tag("defect")
    @DisplayName("F-10: finding an unknown student is an error, not an empty student")
    void findByIdOfAnUnknownStudentThrows() {
        when(students.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.findById(99)).isInstanceOf(NullStudentException.class);
    }

    @Test
    void createSavesTheRequestedFieldsAndCourses() {
        when(students.save(any(Student.class))).thenAnswer(inv -> inv.getArgument(0));
        when(courses.findAllById(Set.of(5L))).thenReturn(List.of(course(5, "Analysis")));
        StudentRequest request = new StudentRequest("Ada", "Math", 3.9, Set.of(5L));
        request.setDateOfBirth(LocalDate.of(1815, 12, 10));

        Student saved = service.create(request);

        assertThat(saved.getName()).isEqualTo("Ada");
        assertThat(saved.getMajor()).isEqualTo("Math");
        assertThat(saved.getGpa()).isEqualTo(3.9);
        assertThat(saved.getDateOfBirth()).isEqualTo(LocalDate.of(1815, 12, 10));
        assertThat(saved.getCourses()).hasValueSatisfying(c -> assertThat(c).hasSize(1));
    }

    @Test
    void updateChangesAnExistingStudent() {
        Student ada = student(1, "Ada", "Math", 3.9);
        when(students.findById(1L)).thenReturn(Optional.of(ada));
        when(students.save(ada)).thenReturn(ada);

        Student updated = service.update(1, new StudentRequest("Ada King", "Poetry", 3.1, null));

        assertThat(updated.getName()).isEqualTo("Ada King");
        assertThat(updated.getMajor()).isEqualTo("Poetry");
    }

    @Test
    void updateOfAnUnknownStudentThrows() {
        when(students.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update(99, new StudentRequest())).isInstanceOf(NullStudentException.class);
    }

    @Test
    void deleteReportsWhetherTheStudentExisted() {
        when(students.existsById(1L)).thenReturn(true);
        when(students.existsById(99L)).thenReturn(false);

        assertThat(service.delete(1)).isTrue();
        assertThat(service.delete(99)).isFalse();
        verify(students).deleteById(1L);
        verify(students, never()).deleteById(99L);
    }

    @Test
    void exportCsvHasAHeaderAndOneLinePerStudent() {
        Student ada = student(1, "Ada", "Math", 3.9);
        ada.setDateOfBirth(LocalDate.of(1815, 12, 10));
        when(students.findAll()).thenReturn(List.of(ada));

        assertThat(service.exportCsv()).isEqualTo("id,name,major,gpa,dateOfBirth\n1,Ada,Math,3.9,1815-12-10\n");
    }
}
