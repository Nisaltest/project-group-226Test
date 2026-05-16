package com.parking.system;

import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.ui.Model;
import java.io.*;

@Controller
public class LoginController {

    private final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @GetMapping("/login")
    public String showLoginPage() {
        return "login";
    }

    @PostMapping("/login")
    public String login(@RequestParam String username, @RequestParam String password, HttpSession session, Model model) {
        try {
            File userFile = new File("users.txt");
            if (userFile.exists()) {
                BufferedReader br = new BufferedReader(new FileReader(userFile));
                String line;
                while ((line = br.readLine()) != null) {
                    String[] details = line.split(",");
                    if (details[0].trim().equals(username) && details[1].trim().equals(password)) {
                        session.setAttribute("userRole", details[2].trim());
                        session.setAttribute("userName", username);
                        br.close();
                        return "redirect:/dashboard";
                    }
                }
                br.close();
            }
        } catch (IOException e) { e.printStackTrace(); }
        model.addAttribute("error", "Invalid Credentials!");
        return "login";
    }

    @GetMapping("/dashboard")
    public String showDashboard(Model model) {
        List<String[]> vehicleList = new ArrayList<>();
        int totalSlots = getTotalSlots();
        try {
            File vFile = new File("vehicles.txt");
            if (vFile.exists()) {
                BufferedReader br = new BufferedReader(new FileReader(vFile));
                String line;
                while ((line = br.readLine()) != null) {
                    String[] data = line.split(",");
                    if(data.length >= 7) vehicleList.add(data);
                }
                br.close();
            }
        } catch (IOException e) { e.printStackTrace(); }

        model.addAttribute("totalSlots", totalSlots);
        model.addAttribute("vehicles", vehicleList);
        model.addAttribute("availableSlots", totalSlots - vehicleList.size());
        return "dashboard";
    }

    @PostMapping("/addVehicle")
    public String addVehicle(@RequestParam String vNumber, @RequestParam String owner,
                             @RequestParam String model, @RequestParam String customerType,
                             @RequestParam("vehicleImage") MultipartFile file, HttpSession session) {
        try {
            String entryUser = (String) session.getAttribute("userName");
            if (entryUser == null) entryUser = "System";

            int totalSlots = getTotalSlots();
            List<String[]> currentVehicles = new ArrayList<>();
            File vFile = new File("vehicles.txt");
            if (vFile.exists()) {
                BufferedReader br = new BufferedReader(new FileReader(vFile));
                String line;
                while ((line = br.readLine()) != null) {
                    String[] data = line.split(",");
                    if(data.length >= 5) currentVehicles.add(data);
                }
                br.close();
            }

            if (currentVehicles.size() < totalSlots) {
                String assignedSlot = "";
                for (int i = 1; i <= totalSlots; i++) {
                    String slotName = "Slot-" + String.format("%02d", i);
                    boolean isOccupied = false;
                    for (String[] v : currentVehicles) {
                        if (v[0].trim().equals(slotName)) { isOccupied = true; break; }
                    }
                    if (!isOccupied) { assignedSlot = slotName; break; }
                }

                String fileName = "default.jpg";
                if (!file.isEmpty()) {
                    String uploadDir = new File("src/main/resources/static/images/uploaded_images/").getAbsolutePath();
                    File dir = new File(uploadDir);
                    if (!dir.exists()) dir.mkdirs();
                    fileName = vNumber.replaceAll("\\s+", "_") + "_" + System.currentTimeMillis() + ".jpg";
                    file.transferTo(new File(dir + File.separator + fileName));
                }

                String entryTime = LocalDateTime.now().format(formatter);
                try (BufferedWriter bw = new BufferedWriter(new FileWriter("vehicles.txt", true))) {
                    bw.write(assignedSlot + "," + vNumber.trim() + "," + owner.trim() + "," +
                            model.trim() + "," + entryTime + "," + customerType + "," + fileName + "," + entryUser);
                    bw.newLine();
                }
            }
        } catch (IOException e) { e.printStackTrace(); }
        return "redirect:/dashboard";
    }

    @GetMapping("/deleteVehicle")
    public String deleteVehicle(@RequestParam String vNumber, HttpSession session, Model model) {
        String owner = "", slot = "", imageName = "default.jpg", entryTimeStr = "", entryUser = "Unknown";
        String exitUser = (String) session.getAttribute("userName");
        if (exitUser == null) exitUser = "System";

        long fee = 0, minutes = 0;
        int rate = getRatePerMinute(); // Settings වලින් rate එක ගන්නවා
        boolean isRemoved = false;
        List<String> remainingLines = new ArrayList<>();

        try {
            File file = new File("vehicles.txt");
            if(file.exists()){
                BufferedReader br = new BufferedReader(new FileReader(file));
                String line;
                while ((line = br.readLine()) != null) {
                    String[] details = line.split(",");
                    if (details[1].trim().equals(vNumber.trim())) {
                        slot = details[0];
                        owner = details[2];
                        entryTimeStr = details[4];
                        imageName = details[6];
                        if (details.length >= 8) entryUser = details[7].trim();

                        LocalDateTime entryTime = LocalDateTime.parse(entryTimeStr.trim(), formatter);
                        Duration duration = Duration.between(entryTime, LocalDateTime.now());
                        minutes = Math.max(1, duration.toMinutes());

                        // ගාස්තු ගණනය කිරීම (Dynamic rate පාවිච්චි කර ඇත)
                        fee = Math.max(50, minutes * rate);
                        isRemoved = true;
                    } else {
                        remainingLines.add(line);
                    }
                }
                br.close();
            }

            if (isRemoved) {
                PrintWriter pw = new PrintWriter(new FileWriter("vehicles.txt"));
                for (String l : remainingLines) pw.println(l);
                pw.close();

                try (BufferedWriter historyBw = new BufferedWriter(new FileWriter("history.txt", true))) {
                    String exitTime = LocalDateTime.now().format(formatter);
                    String handledBy = entryUser + " | " + exitUser;
                    historyBw.write(slot + "," + vNumber + "," + owner + "," + fee + "," + exitTime + "," + imageName + "," + entryTimeStr + "," + handledBy);
                    historyBw.newLine();
                }
            }
            model.addAttribute("vNumber", vNumber);
            model.addAttribute("owner", owner);
            model.addAttribute("minutes", minutes);
            model.addAttribute("fee", fee);
        } catch (Exception e) { e.printStackTrace(); }
        return "invoice";
    }

    @GetMapping("/history")
    public String showHistory(HttpSession session, Model model) {
        if (!"ADMIN".equals(session.getAttribute("userRole"))) return "redirect:/dashboard";

        List<String[]> historyList = new ArrayList<>();
        long totalEarnings = 0, todayEarnings = 0;
        String todayDate = java.time.LocalDate.now().toString();

        Map<String, Long> dailyEarnings = new LinkedHashMap<>();
        Map<String, Long> monthlyEarnings = new LinkedHashMap<>();

        try {
            File file = new File("history.txt");
            if (file.exists()) {
                BufferedReader br = new BufferedReader(new FileReader(file));
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.trim().isEmpty()) continue;
                    String[] data = line.split(",");
                    if (data.length >= 8) {
                        historyList.add(data);
                        try {
                            long fee = Long.parseLong(data[3].trim());
                            totalEarnings += fee;
                            String date = data[4].trim().split(" ")[0];
                            String month = date.substring(0, 7);
                            if (date.equals(todayDate)) todayEarnings += fee;
                            dailyEarnings.put(date, dailyEarnings.getOrDefault(date, 0L) + fee);
                            monthlyEarnings.put(month, monthlyEarnings.getOrDefault(month, 0L) + fee);
                        } catch (Exception e) { e.printStackTrace(); }
                    }
                }
                br.close();
            }
        } catch (IOException e) { e.printStackTrace(); }

        model.addAttribute("history", historyList);
        model.addAttribute("totalEarnings", totalEarnings);
        model.addAttribute("todayEarnings", todayEarnings);
        model.addAttribute("dailyEarnings", dailyEarnings);
        model.addAttribute("monthlyEarnings", monthlyEarnings);
        return "history";
    }

    @GetMapping("/adminSettings")
    public String showSettings(HttpSession session, Model model) {
        if (!"ADMIN".equals(session.getAttribute("userRole"))) return "redirect:/dashboard";

        // JSP එකේ පෙන්වීමට වර්තමාන අගයන් pass කිරීම
        model.addAttribute("totalSlots", getTotalSlots());
        model.addAttribute("currentRate", getRatePerMinute());
        return "adminSettings";
    }

    @PostMapping("/updateSettings")
    public String updateSettings(@RequestParam int newLimit, @RequestParam int newRate, HttpSession session, RedirectAttributes ra) {
        if ("ADMIN".equals(session.getAttribute("userRole"))) {
            try (PrintWriter out = new PrintWriter(new FileWriter("settings.txt"))) {
                out.println(newLimit);
                out.println(newRate);
            } catch (IOException e) { e.printStackTrace(); }
        }
        ra.addFlashAttribute("msg", "Settings Updated Successfully!");
        return "redirect:/adminSettings";
    }

    private int getRatePerMinute() {
        try {
            File file = new File("settings.txt");
            if (file.exists()) {
                BufferedReader br = new BufferedReader(new FileReader(file));
                br.readLine(); // Slots පේළිය මඟ හරින්න
                String line = br.readLine(); // Rate එක ගන්න
                br.close();
                if (line != null) return Integer.parseInt(line.trim());
            }
        } catch (Exception e) { e.printStackTrace(); }
        return 2; // Default rate
    }

    private int getTotalSlots() {
        try {
            File file = new File("settings.txt");
            if (file.exists()) {
                BufferedReader br = new BufferedReader(new FileReader(file));
                String line = br.readLine();
                br.close();
                if (line != null) return Integer.parseInt(line.trim());
            }
        } catch (Exception e) { e.printStackTrace(); }
        return 10; // Default slots
    }

    @GetMapping("/logout")
    public String logout(HttpSession session) {
        session.invalidate();
        return "redirect:/login";
    }

    // --- User Management (කලින් තිබූ ලෙසම) ---
    @GetMapping("/userManagement")
    public String userManagement(HttpSession session, Model model) {
        if (!"ADMIN".equals(session.getAttribute("userRole"))) return "redirect:/dashboard";
        List<String[]> userList = new ArrayList<>();
        try {
            File uFile = new File("users.txt");
            if (uFile.exists()) {
                BufferedReader br = new BufferedReader(new FileReader(uFile));
                String line;
                while ((line = br.readLine()) != null) {
                    String[] uData = line.split(",");
                    if(uData.length >= 3) userList.add(uData);
                }
                br.close();
            }
        } catch (IOException e) { e.printStackTrace(); }
        model.addAttribute("allUsers", userList);
        return "userManagement";
    }

    @PostMapping("/addUser")
    public String addUser(@RequestParam String newUsername, @RequestParam String newPassword, @RequestParam String role, HttpSession session) {
        if ("ADMIN".equals(session.getAttribute("userRole"))) {
            try (PrintWriter out = new PrintWriter(new BufferedWriter(new FileWriter("users.txt", true)))) {
                out.println(newUsername.trim() + "," + newPassword.trim() + "," + role.trim());
            } catch (IOException e) { e.printStackTrace(); }
        }
        return "redirect:/userManagement";
    }

    @GetMapping("/deleteUser")
    public String deleteUser(@RequestParam String username, HttpSession session) {
        if ("ADMIN".equals(session.getAttribute("userRole"))) {
            try {
                List<String> lines = new ArrayList<>();
                File file = new File("users.txt");
                if(file.exists()){
                    BufferedReader br = new BufferedReader(new FileReader(file));
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (!line.startsWith(username + ",")) lines.add(line);
                    }
                    br.close();
                    PrintWriter pw = new PrintWriter(new FileWriter("users.txt"));
                    for (String l : lines) pw.println(l);
                    pw.close();
                }
            } catch (IOException e) { e.printStackTrace(); }
        }
        return "redirect:/userManagement";
    }
}