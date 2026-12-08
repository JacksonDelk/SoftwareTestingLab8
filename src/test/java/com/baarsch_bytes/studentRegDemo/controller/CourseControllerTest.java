package com.baarsch_bytes.studentRegDemo.controller;

import com.baarsch_bytes.studentRegDemo.dto.CourseRequest;
import com.baarsch_bytes.studentRegDemo.dto.CourseResponse;
import com.baarsch_bytes.studentRegDemo.exception.GlobalExceptionHandler;
import com.baarsch_bytes.studentRegDemo.exception.NullCourseException;
import com.baarsch_bytes.studentRegDemo.exception.NullStudentException;
import com.baarsch_bytes.studentRegDemo.exception.RosterConflictException;
import com.baarsch_bytes.studentRegDemo.model.Student;
import com.baarsch_bytes.studentRegDemo.service.CourseService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Tests the HTTP layer only: the service is a mock, and no server or database is started. */
@ExtendWith(MockitoExtension.class)
class CourseControllerTest {

    @Mock
    CourseService service;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new CourseController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static CourseResponse course(long id, String name) {
        CourseResponse c = new CourseResponse();
        c.setId(id);
        c.setName(name);
        c.setInstructor(7L);
        c.setMaxSize(30);
        c.setRoom("MCS 201");
        c.setRoster(Set.of());
        c.setStatus("OPEN");
        return c;
    }

    private static final String VALID_COURSE = "{\"name\":\"Testing\",\"instructor\":7,\"maxSize\":30,\"room\":\"MCS 201\"}";

    @Test
    void listReturnsEveryCourse() throws Exception {
        when(service.findAll(null)).thenReturn(List.of(course(1, "Testing"), course(2, "Design")));
        mvc.perform(get("/api/courses"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].name").value("Design"));
    }

    @Test
    void getReturnsOneCourse() throws Exception {
        when(service.findById(1)).thenReturn(course(1, "Testing"));
        mvc.perform(get("/api/courses/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.room").value("MCS 201"))
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    void getOfAnUnknownCourseIsNotFoundWithAnErrorBody() throws Exception {
        when(service.findById(99)).thenThrow(new NullCourseException());
        mvc.perform(get("/api/courses/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("No such course exists"))
                .andExpect(jsonPath("$.path").value("/api/courses/99"));
    }

    @Test
    void createAnswersCreatedWithALocation() throws Exception {
        when(service.create(any(CourseRequest.class))).thenReturn(course(5, "Testing"));
        mvc.perform(post("/api/courses").contentType(MediaType.APPLICATION_JSON).content(VALID_COURSE))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/courses/5")))
                .andExpect(jsonPath("$.id").value(5));
    }

    @Test
    void updateReturnsTheUpdatedCourse() throws Exception {
        when(service.update(eq(5L), any(CourseRequest.class))).thenReturn(course(5, "Renamed"));
        mvc.perform(put("/api/courses/5").contentType(MediaType.APPLICATION_JSON).content(VALID_COURSE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"));
    }

    @Test
    void deleteAnswersNoContent() throws Exception {
        mvc.perform(delete("/api/courses/5")).andExpect(status().isNoContent());
        verify(service).delete(5);
    }

    @Test
    void deleteOfAnUnknownCourseIsNotFound() throws Exception {
        doThrow(new NullCourseException()).when(service).delete(99);
        mvc.perform(delete("/api/courses/99")).andExpect(status().isNotFound());
    }

    @Test
    void addStudentAnswersWithTheStudentsName() throws Exception {
        Student ada = new Student("Ada", "Math", 3.9);
        when(service.addStudent(5, 1)).thenReturn(ada);
        mvc.perform(put("/api/courses/addStudent/5").contentType(MediaType.APPLICATION_JSON).content("1"))
                .andExpect(status().isOk())
                .andExpect(content().string("Ada added successfully"));
    }

    @Test
    void addStudentToAFullCourseIsRejected() throws Exception {
        when(service.addStudent(5, 1)).thenThrow(new RosterConflictException("Course is full"));
        mvc.perform(put("/api/courses/addStudent/5").contentType(MediaType.APPLICATION_JSON).content("1"))
                .andExpect(status().is4xxClientError())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Course is full")));
    }

    @Test
    void addStudentWithAnUnknownIdIsRejected() throws Exception {
        when(service.addStudent(5, 99)).thenThrow(new NullStudentException());
        mvc.perform(put("/api/courses/addStudent/5").contentType(MediaType.APPLICATION_JSON).content("99"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @Tag("defect")
    @DisplayName("F-17: adding an unknown student answers 404, not 400")
    void addUnknownStudentIsNotFound() throws Exception {
        when(service.addStudent(5, 99)).thenThrow(new NullStudentException());
        mvc.perform(put("/api/courses/addStudent/5").contentType(MediaType.APPLICATION_JSON).content("99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void removeStudentReturnsTheCourse() throws Exception {
        when(service.removeStudent(5, 1)).thenReturn(course(5, "Testing"));
        mvc.perform(put("/api/courses/removeStudent/5").contentType(MediaType.APPLICATION_JSON).content("1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5));
    }

    @Test
    void removeAStudentWhoIsNotEnrolledIsAConflict() throws Exception {
        when(service.removeStudent(5, 1)).thenThrow(new RosterConflictException("Student not in that course"));
        mvc.perform(put("/api/courses/removeStudent/5").contentType(MediaType.APPLICATION_JSON).content("1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Student not in that course"));
    }

    @Test
    void getEnrollmentReturnsTheCount() throws Exception {
        when(service.getEnrollment(5)).thenReturn(3L);
        mvc.perform(get("/api/courses/getEnrollment/5"))
                .andExpect(status().isOk())
                .andExpect(content().string("3"));
    }

    @Test
    void getEnrollmentOfAnUnknownCourseAnswersMinusOne() throws Exception {
        when(service.getEnrollment(99)).thenThrow(new NullCourseException());
        mvc.perform(get("/api/courses/getEnrollment/99"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string("-1"));
    }

    @Test
    void anUnknownMethodIsRejectedWithAnErrorBody() throws Exception {
        mvc.perform(delete("/api/courses"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }
}
