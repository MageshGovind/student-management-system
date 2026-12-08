import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

/**
 * ============================================================================
 * MODULE 04: JAVA DATABASE & JDBC - STUDENT MANAGEMENT SYSTEM (SINGLE FILE)
 * ============================================================================
 * Features:
 * 1. Automatic MySQL Database & Table Setup (students & audit_logs)
 * 2. JDBC Driver Loading & Connection Management
 * 3. Secure CRUD Operations using PreparedStatement (SQL Injection Prevention)
 * 4. ACID Transaction Management (setAutoCommit(false), commit(), rollback())
 * 5. Interactive Java CLI Frontend
 *
 * Setup & Run:
 *   1. Update DB_USER and DB_PASSWORD below to match your MySQL credentials.
 *   2. Compile: javac -cp ".;mysql-connector-j-8.x.x.jar" StudentManagementSystem.java
 *   3. Run:     java -cp ".;mysql-connector-j-8.x.x.jar" StudentManagementSystem
 *   (Note: Use ':' instead of ';' on Linux/macOS)
 * ============================================================================
 */
public class StudentManagementSystem {

    // Database Configuration
    private static final String SERVER_URL = "jdbc:mysql://localhost:3306/?useSSL=false&serverTimezone=UTC";
    private static final String DB_NAME = "student_management_db";
    private static final String DB_URL = "jdbc:mysql://localhost:3306/" + DB_NAME + "?useSSL=false&serverTimezone=UTC";
    private static final String DB_USER = "root";
    private static final String DB_PASSWORD = "your_mysql_password"; // <-- Update with your MySQL password

    private static final Scanner scanner = new Scanner(System.in);

    // ========================================================================
    // MODEL CLASS: Student
    // ========================================================================
    static class Student {
        private int studentId;
        private String fullName;
        private String email;
        private String course;
        private double gpa;
        private Timestamp enrollmentDate;

        public Student(String fullName, String email, String course, double gpa) {
            this.fullName = fullName;
            this.email = email;
            this.course = course;
            this.gpa = gpa;
        }

        public Student(int studentId, String fullName, String email, String course, double gpa, Timestamp enrollmentDate) {
            this.studentId = studentId;
            this.fullName = fullName;
            this.email = email;
            this.course = course;
            this.gpa = gpa;
            this.enrollmentDate = enrollmentDate;
        }

        @Override
        public String toString() {
            return String.format("ID: %-4d | Name: %-20s | Email: %-26s | Course: %-18s | GPA: %.2f",
                    studentId, fullName, email, course, gpa);
        }
    }

    // ========================================================================
    // DATABASE CONNECTION & SCHEMA INITIALIZATION
    // ========================================================================
    static {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            System.err.println("ERROR: MySQL JDBC Driver not found! Add mysql-connector-j JAR to classpath.");
            e.printStackTrace();
        }
    }

    private static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD);
    }

    /**
     * Automatically creates the database, tables, and sample data if they do not exist.
     */
    private static void initializeDatabase() {
        String createDbSQL = "CREATE DATABASE IF NOT EXISTS " + DB_NAME;
        String createStudentsTableSQL = """
                CREATE TABLE IF NOT EXISTS students (
                    student_id INT AUTO_INCREMENT PRIMARY KEY,
                    full_name VARCHAR(100) NOT NULL,
                    email VARCHAR(100) UNIQUE NOT NULL,
                    course VARCHAR(100) NOT NULL,
                    gpa DECIMAL(3, 2) DEFAULT 0.00,
                    enrollment_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """;
        String createAuditTableSQL = """
                CREATE TABLE IF NOT EXISTS audit_logs (
                    log_id INT AUTO_INCREMENT PRIMARY KEY,
                    action_type VARCHAR(50) NOT NULL,
                    description VARCHAR(255) NOT NULL,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """;

        try (Connection serverConn = DriverManager.getConnection(SERVER_URL, DB_USER, DB_PASSWORD);
             Statement stmt = serverConn.createStatement()) {
            stmt.executeUpdate(createDbSQL);
        } catch (SQLException e) {
            System.err.println("Failed to connect to MySQL server. Check DB_USER and DB_PASSWORD: " + e.getMessage());
            System.exit(1);
        }

        try (Connection dbConn = getConnection();
             Statement stmt = dbConn.createStatement()) {
            stmt.executeUpdate(createStudentsTableSQL);
            stmt.executeUpdate(createAuditTableSQL);

            // Insert sample seed data only if students table is empty
            try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM students")) {
                if (rs.next() && rs.getInt(1) == 0) {
                    stmt.executeUpdate("""
                            INSERT INTO students (full_name, email, course, gpa) VALUES
                            ('Aarav Sharma', 'aarav.sharma@example.com', 'Computer Science', 3.85),
                            ('Priya Nair', 'priya.nair@example.com', 'Data Engineering', 3.92),
                            ('Rohan Verma', 'rohan.verma@example.com', 'Cloud Computing', 3.60)
                            """);
                }
            }
            System.out.println("Database '" + DB_NAME + "' initialized and ready.");
        } catch (SQLException e) {
            System.err.println("Database initialization error: " + e.getMessage());
            System.exit(1);
        }
    }

    // ========================================================================
    // CRUD & TRANSACTION OPERATIONS (PreparedStatement + ACID Transactions)
    // ========================================================================

    // 1. CREATE (Transactional Insert across 'students' and 'audit_logs')
    private static boolean addStudentWithAudit(Student student) {
        String insertStudentSQL = "INSERT INTO students (full_name, email, course, gpa) VALUES (?, ?, ?, ?)";
        String insertAuditSQL = "INSERT INTO audit_logs (action_type, description) VALUES (?, ?)";

        Connection conn = null;
        try {
            conn = getConnection();
            conn.setAutoCommit(false); // Start ACID Transaction

            try (PreparedStatement studentStmt = conn.prepareStatement(insertStudentSQL, Statement.RETURN_GENERATED_KEYS);
                 PreparedStatement auditStmt = conn.prepareStatement(insertAuditSQL)) {

                studentStmt.setString(1, student.fullName);
                studentStmt.setString(2, student.email);
                studentStmt.setString(3, student.course);
                studentStmt.setDouble(4, student.gpa);

                if (studentStmt.executeUpdate() == 0) {
                    throw new SQLException("Creating student failed, no rows affected.");
                }

                int generatedId = -1;
                try (ResultSet keys = studentStmt.getGeneratedKeys()) {
                    if (keys.next()) {
                        generatedId = keys.getInt(1);
                    }
                }

                auditStmt.setString(1, "CREATE_STUDENT");
                auditStmt.setString(2, "Added student ID " + generatedId + ": " + student.fullName);
                auditStmt.executeUpdate();

                conn.commit(); // Commit both operations together
                return true;

            } catch (SQLException e) {
                if (conn != null) {
                    System.err.println("Transaction failed! Rolling back...");
                    conn.rollback();
                }
                System.err.println("Insert error: " + e.getMessage());
                return false;
            }
        } catch (SQLException e) {
            System.err.println("Connection error: " + e.getMessage());
            return false;
        } finally {
            if (conn != null) {
                try {
                    conn.setAutoCommit(true);
                    conn.close();
                } catch (SQLException ignored) {}
            }
        }
    }

    // 2. READ ALL
    private static List<Student> getAllStudents() {
        List<Student> list = new ArrayList<>();
        String query = "SELECT student_id, full_name, email, course, gpa, enrollment_date FROM students ORDER BY student_id ASC";

        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(query);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                list.add(new Student(
                        rs.getInt("student_id"),
                        rs.getString("full_name"),
                        rs.getString("email"),
                        rs.getString("course"),
                        rs.getDouble("gpa"),
                        rs.getTimestamp("enrollment_date")
                ));
            }
        } catch (SQLException e) {
            System.err.println("Fetch error: " + e.getMessage());
        }
        return list;
    }

    // 3. READ BY ID
    private static Student getStudentById(int id) {
        String query = "SELECT student_id, full_name, email, course, gpa, enrollment_date FROM students WHERE student_id = ?";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(query)) {

            stmt.setInt(1, id);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return new Student(
                            rs.getInt("student_id"),
                            rs.getString("full_name"),
                            rs.getString("email"),
                            rs.getString("course"),
                            rs.getDouble("gpa"),
                            rs.getTimestamp("enrollment_date")
                    );
                }
            }
        } catch (SQLException e) {
            System.err.println("Search error: " + e.getMessage());
        }
        return null;
    }

    // 4. UPDATE (Transactional Update + Audit Log)
    private static boolean updateStudent(int id, String newCourse, double newGpa) {
        String updateSQL = "UPDATE students SET course = ?, gpa = ? WHERE student_id = ?";
        String auditSQL = "INSERT INTO audit_logs (action_type, description) VALUES (?, ?)";

        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement updateStmt = conn.prepareStatement(updateSQL);
                 PreparedStatement auditStmt = conn.prepareStatement(auditSQL)) {

                updateStmt.setString(1, newCourse);
                updateStmt.setDouble(2, newGpa);
                updateStmt.setInt(3, id);

                if (updateStmt.executeUpdate() == 0) {
                    conn.rollback();
                    return false;
                }

                auditStmt.setString(1, "UPDATE_STUDENT");
                auditStmt.setString(2, "Updated student ID " + id + " -> Course: " + newCourse + ", GPA: " + newGpa);
                auditStmt.executeUpdate();

                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                System.err.println("Update rolled back: " + e.getMessage());
                return false;
            }
        } catch (SQLException e) {
            System.err.println("Connection error: " + e.getMessage());
            return false;
        }
    }

    // 5. DELETE (Transactional Delete + Audit Log)
    private static boolean deleteStudent(int id) {
        String deleteSQL = "DELETE FROM students WHERE student_id = ?";
        String auditSQL = "INSERT INTO audit_logs (action_type, description) VALUES (?, ?)";

        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement deleteStmt = conn.prepareStatement(deleteSQL);
                 PreparedStatement auditStmt = conn.prepareStatement(auditSQL)) {

                deleteStmt.setInt(1, id);
                if (deleteStmt.executeUpdate() == 0) {
                    conn.rollback();
                    return false;
                }

                auditStmt.setString(1, "DELETE_STUDENT");
                auditStmt.setString(2, "Deleted student ID " + id);
                auditStmt.executeUpdate();

                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                System.err.println("Delete rolled back: " + e.getMessage());
                return false;
            }
        } catch (SQLException e) {
            System.err.println("Connection error: " + e.getMessage());
            return false;
        }
    }

    // 6. VIEW AUDIT LOGS
    private static List<String> getAuditLogs() {
        List<String> logs = new ArrayList<>();
        String query = "SELECT action_type, description, created_at FROM audit_logs ORDER BY log_id DESC LIMIT 15";
        try (Connection conn = getConnection();
             PreparedStatement stmt = conn.prepareStatement(query);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                logs.add(String.format("[%s] %-15s | %s",
                        rs.getTimestamp("created_at"),
                        rs.getString("action_type"),
                        rs.getString("description")));
            }
        } catch (SQLException e) {
            System.err.println("Audit log error: " + e.getMessage());
        }
        return logs;
    }

    // ========================================================================
    // CLI FRONTEND MENU
    // ========================================================================
    public static void main(String[] args) {
        System.out.println("======================================================");
        System.out.println("   JAVA + MYSQL STUDENT MANAGEMENT SYSTEM (JDBC CLI)  ");
        System.out.println("======================================================");

        initializeDatabase();

        boolean running = true;
        while (running) {
            System.out.println("\n--- MAIN MENU ---");
            System.out.println("1. Add New Student (Transactional CRUD)");
            System.out.println("2. View All Students");
            System.out.println("3. Search Student by ID");
            System.out.println("4. Update Student Course & GPA");
            System.out.println("5. Delete Student");
            System.out.println("6. View Transaction Audit Logs");
            System.out.println("0. Exit");
            System.out.print("Enter your choice: ");

            String choice = scanner.nextLine().trim();
            switch (choice) {
                case "1" -> handleAddStudent();
                case "2" -> handleViewAllStudents();
                case "3" -> handleSearchStudent();
                case "4" -> handleUpdateStudent();
                case "5" -> handleDeleteStudent();
                case "6" -> handleViewAuditLogs();
                case "0" -> {
                    running = false;
                    System.out.println("Exiting application. Goodbye!");
                }
                default -> System.out.println("Invalid option. Please try again.");
            }
        }
        scanner.close();
    }

    private static void handleAddStudent() {
        try {
            System.out.print("Enter Full Name: ");
            String name = scanner.nextLine().trim();
            System.out.print("Enter Email: ");
            String email = scanner.nextLine().trim();
            System.out.print("Enter Course: ");
            String course = scanner.nextLine().trim();
            System.out.print("Enter GPA (0.00 - 4.00): ");
            double gpa = Double.parseDouble(scanner.nextLine().trim());

            if (gpa < 0.0 || gpa > 4.0) {
                System.out.println("GPA must be between 0.00 and 4.00.");
                return;
            }

            if (addStudentWithAudit(new Student(name, email, course, gpa))) {
                System.out.println("Success! Student added and audit log committed.");
            } else {
                System.out.println("Failed to add student.");
            }
        } catch (NumberFormatException e) {
            System.out.println("Invalid GPA format. Please enter a numeric value.");
        }
    }

    private static void handleViewAllStudents() {
        List<Student> students = getAllStudents();
        System.out.println("\n--- STUDENT RECORDS ---");
        if (students.isEmpty()) {
            System.out.println("No student records found.");
        } else {
            students.forEach(System.out::println);
        }
    }

    private static void handleSearchStudent() {
        try {
            System.out.print("Enter Student ID: ");
            int id = Integer.parseInt(scanner.nextLine().trim());
            Student student = getStudentById(id);
            System.out.println(student != null ? "Record Found: " + student : "No student found with ID: " + id);
        } catch (NumberFormatException e) {
            System.out.println("Invalid ID format.");
        }
    }

    private static void handleUpdateStudent() {
        try {
            System.out.print("Enter Student ID to update: ");
            int id = Integer.parseInt(scanner.nextLine().trim());
            System.out.print("Enter New Course: ");
            String course = scanner.nextLine().trim();
            System.out.print("Enter New GPA (0.00 - 4.00): ");
            double gpa = Double.parseDouble(scanner.nextLine().trim());

            if (updateStudent(id, course, gpa)) {
                System.out.println("Success! Student record updated.");
            } else {
                System.out.println("Update failed. Check if Student ID exists.");
            }
        } catch (NumberFormatException e) {
            System.out.println("Invalid numeric input.");
        }
    }

    private static void handleDeleteStudent() {
        try {
            System.out.print("Enter Student ID to delete: ");
            int id = Integer.parseInt(scanner.nextLine().trim());
            if (deleteStudent(id)) {
                System.out.println("Success! Student record deleted.");
            } else {
                System.out.println("Delete failed. Check if Student ID exists.");
            }
        } catch (NumberFormatException e) {
            System.out.println("Invalid ID format.");
        }
    }

    private static void handleViewAuditLogs() {
        List<String> logs = getAuditLogs();
        System.out.println("\n--- RECENT TRANSACTION AUDIT LOGS ---");
        if (logs.isEmpty()) {
            System.out.println("No audit logs available.");
        } else {
            logs.forEach(System.out::println);
        }
    }
}
