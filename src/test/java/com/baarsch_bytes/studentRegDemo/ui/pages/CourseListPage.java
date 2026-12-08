package com.baarsch_bytes.studentRegDemo.ui.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

/** A Page Object for the Courses page (the home page). */
public class CourseListPage {

    private final WebDriver driver;
    private final WebDriverWait wait;
    private final String baseUrl;

    private static final By TABLE = By.id("course-list-table");
    private static final By NAME_INPUT = By.id("new-course-name");
    private static final By INSTRUCTOR_INPUT = By.id("new-course-instructor");
    private static final By MAX_SIZE_INPUT = By.id("new-course-max-size");
    private static final By ROOM_INPUT = By.id("new-course-room");
    private static final By ADD_BUTTON = By.cssSelector("#new-course-fields button");
    private static final By REMOVE_SELECT = By.id("remove-student-select");

    public CourseListPage(WebDriver driver, WebDriverWait wait, String baseUrl) {
        this.driver = driver;
        this.wait = wait;
        this.baseUrl = baseUrl;
    }

    /** Opens the page and waits until the course table has loaded. */
    public CourseListPage open() {
        driver.get(baseUrl + "/");
        wait.until(ExpectedConditions.visibilityOfElementLocated(TABLE));
        return this;
    }

    public void submitNewCourse(String name, String instructor, String maxSize, String room) {
        type(NAME_INPUT, name);
        type(INSTRUCTOR_INPUT, instructor);
        type(MAX_SIZE_INPUT, maxSize);
        type(ROOM_INPUT, room);
        driver.findElement(ADD_BUTTON).click();
    }

    /** Waits until a row for the course with this exact name appears, and returns its id. */
    public long waitForCourseNamed(String name) {
        By nameCell = By.xpath("//td[starts-with(@id,'course-name-') and normalize-space(.)='" + name + "']");
        WebElement cell = wait.until(ExpectedConditions.visibilityOfElementLocated(nameCell));
        return Long.parseLong(cell.getDomAttribute("id").substring("course-name-".length()));
    }

    public String newCourseNameField() {
        return driver.findElement(NAME_INPUT).getDomProperty("value");
    }

    /** Waits until the new-course form is empty again, as it should be after adding a course. */
    public void waitForEmptyForm() {
        wait.until(d -> newCourseNameField().isEmpty()
                && d.findElement(ROOM_INPUT).getDomProperty("value").isEmpty());
    }

    public String cell(String column, long courseId) {
        return driver.findElement(By.id("course-" + column + "-" + courseId)).getText();
    }

    /** Picks a student in a course's "Add Student" list and clicks its button. */
    public void enroll(long courseId, long studentId) {
        WebElement row = row(courseId);
        WebElement select = row.findElement(By.id("select-student"));
        wait.until(d -> !select.findElements(By.cssSelector("option[value='" + studentId + "']")).isEmpty());
        new Select(select).selectByValue(Long.toString(studentId));
        row.findElement(By.id("add-student-button")).click();
    }

    /** Opens a course's edit row, picks an enrolled student to remove, and clicks Remove. */
    public void removeStudent(long courseId, long studentId) {
        row(courseId).findElement(By.id("edit-course-button")).click();
        WebElement select = wait.until(ExpectedConditions.visibilityOfElementLocated(REMOVE_SELECT));
        new Select(select).selectByValue(Long.toString(studentId));
        driver.findElement(By.id("remove-student-button")).click();
    }

    /** Waits until the course's enrolled count shows this number. */
    public void waitForEnrolledCount(long courseId, int count) {
        wait.until(ExpectedConditions.textToBe(By.id("course-roster-" + courseId), Integer.toString(count)));
    }

    private WebElement row(long courseId) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("course-row-" + courseId)));
    }

    private void type(By locator, String text) {
        WebElement input = driver.findElement(locator);
        input.clear();
        input.sendKeys(text);
    }
}
