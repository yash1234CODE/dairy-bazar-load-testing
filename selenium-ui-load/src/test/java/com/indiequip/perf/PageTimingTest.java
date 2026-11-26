package com.indiequip.perf;

import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.testng.Assert;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class PageTimingTest {
    private static final String[] MODULES = {
        "https://website.indiequip.com/",             // Home
        "https://website.indiequip.com/marketplace",  // Explore Machines
        "https://website.indiequip.com/store",        // Store
        "https://website.indiequip.com/calculator",   // Yield Calculator
        "https://website.indiequip.com/sops",         // Learning Hub
        "https://website.indiequip.com/calendar",     // Calendar
        "https://website.indiequip.com/auth"          // Login
    };

    private static final ThreadLocal<WebDriver> DRIVER = new ThreadLocal<>();
    private static final Queue<PageResult> RESULTS = new ConcurrentLinkedQueue<>();

    @BeforeMethod
    public void setUp() {
        ChromeOptions options = new ChromeOptions();
        options.addArguments(
        	    "--headless=new",
        	    "--window-size=1920,1080",
        	    "--disable-gpu",
        	    "--disable-dev-shm-usage",
        	    "--no-sandbox"
        	);
        	WebDriver driver = new ChromeDriver(options);
        	driver.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(45));
        DRIVER.set(driver);
    }

    @Test(invocationCount = 3, threadPoolSize = 1)
    public void measureAllModules() {
        WebDriver driver = DRIVER.get();
        WebDriverWait wait = new WebDriverWait(driver, Duration.ofSeconds(15));

        for (String url : MODULES) {
            visitAndMeasure(driver, wait, url);
        }
    }

    private void visitAndMeasure(WebDriver driver, WebDriverWait wait, String url) {
        long startMs = System.currentTimeMillis();
        driver.get(url);
        wait.until(ExpectedConditions.presenceOfElementLocated(By.tagName("body")));
        wait.until(d -> "complete".equals(((JavascriptExecutor) d).executeScript("return document.readyState")));
        long wallClockMs = System.currentTimeMillis() - startMs;

        String title = driver.getTitle();
        Assert.assertFalse(title == null || title.isBlank(), "Blank title on URL: " + url);

        String bodyText = driver.findElement(By.tagName("body")).getText();
        Assert.assertFalse(bodyText.isBlank(), "Blank rendered page on URL: " + url);

        JavascriptExecutor js = (JavascriptExecutor) driver;
        @SuppressWarnings("unchecked")
        Map<String, Object> nav = (Map<String, Object>) js.executeScript(
            "const e = performance.getEntriesByType('navigation')[0];" +
            "return e ? {" +
            "  ttfbMs: Math.round(e.responseStart)," +
            "  domMs: Math.round(e.domContentLoadedEventEnd)," +
            "  loadMs: Math.round(e.loadEventEnd)" +
            "} : {ttfbMs: -1, domMs: -1, loadMs: -1};"
        );

        long ttfbMs = toLong(nav.get("ttfbMs"));
        long domMs = toLong(nav.get("domMs"));
        long fullLoadMs = toLong(nav.get("loadMs"));

        RESULTS.add(new PageResult(url, wallClockMs, ttfbMs, domMs, fullLoadMs));
        System.out.printf("[%s] %s | Wall=%d ms | TTFB=%d ms | DOM=%d ms | FullLoad=%d ms%n",
            Thread.currentThread().getName(), url, wallClockMs, ttfbMs, domMs, fullLoadMs);
    }

    private long toLong(Object val) {
        return val instanceof Number ? ((Number) val).longValue() : -1L;
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() {
        WebDriver driver = DRIVER.get();
        if (driver != null) {
            driver.quit();
            DRIVER.remove();
        }
    }

    @AfterClass(alwaysRun = true)
    public void printPerModuleSummary() {
        Map<String, List<PageResult>> byUrl = new LinkedHashMap<>();
        for (String m : MODULES) {
            byUrl.put(m, new ArrayList<>());
        }
        for (PageResult r : RESULTS) {
            byUrl.computeIfAbsent(r.url, k -> new ArrayList<>()).add(r);
        }

        System.out.println("\n==================== SELENIUM PER-MODULE SUMMARY ====================");
        System.out.printf("%-48s | %5s | %8s | %8s | %8s | %8s%n",
            "Module URL", "Runs", "AvgWall", "MaxWall", "AvgTTFB", "AvgLoad");
        System.out.println("------------------------------------------------------------------------------------------------");
        for (Map.Entry<String, List<PageResult>> entry : byUrl.entrySet()) {
            List<PageResult> list = entry.getValue();
            if (list.isEmpty()) continue;
            long sumWall = 0, maxWall = 0, sumTtfb = 0, sumLoad = 0;
            for (PageResult r : list) {
                sumWall += r.wallMs;
                if (r.wallMs > maxWall) maxWall = r.wallMs;
                sumTtfb += Math.max(0, r.ttfbMs);
                sumLoad += Math.max(0, r.fullLoadMs);
            }
            int c = list.size();
            System.out.printf("%-48s | %5d | %6d ms | %6d ms | %6d ms | %6d ms%n",
                entry.getKey(), c, sumWall / c, maxWall, sumTtfb / c, sumLoad / c);
        }
        System.out.println("=====================================================================\n");
    }

    private static class PageResult {
        final String url;
        final long wallMs, ttfbMs, domMs, fullLoadMs;

        PageResult(String url, long wallMs, long ttfbMs, long domMs, long fullLoadMs) {
            this.url = url;
            this.wallMs = wallMs;
            this.ttfbMs = ttfbMs;
            this.domMs = domMs;
            this.fullLoadMs = fullLoadMs;
        }
    }
}