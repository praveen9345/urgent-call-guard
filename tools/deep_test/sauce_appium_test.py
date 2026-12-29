#!/usr/bin/env python3
"""Sauce Labs real-device Appium smoke + vitals (free trial minutes: keep short).

What Sauce CAN do: autoGrantPermissions (runtime POST_NOTIFICATIONS),
real-device UI, video, device/Appium logs, Device Vitals (CPU/memory/
responsiveness, enable Instrumentation+Vitals in App Management first),
allowlisted mobile:shell (dumpsys, pm clear, input, getprop...).
What Sauce CANNOT do on public/free devices: grant notification-listener,
DND policy or battery exemption — mobile:shell allowlist excludes
`settings put secure`, `cmd notification`, `pm grant`,
`dumpsys deviceidle whitelist`. Use the emulator workflow for those.

Env only, never hardcode: SAUCE_USERNAME, SAUCE_ACCESS_KEY,
SAUCE_APP (storage:filename=... or storage id), SAUCE_REGION=eu-central-1
"""
import os, sys, time
from appium import webdriver
from appium.options.android import UiAutomator2Options
from selenium.webdriver.common.by import By

user, key = os.environ["SAUCE_USERNAME"], os.environ["SAUCE_ACCESS_KEY"]
region = os.getenv("SAUCE_REGION", "eu-central-1")
opts = UiAutomator2Options()
opts.platform_name = "Android"
opts.automation_name = "UiAutomator2"
opts.device_name = os.getenv("SAUCE_DEVICE", "Samsung Galaxy S23 FE")
opts.platform_version = os.getenv("SAUCE_ANDROID", "16")
opts.app = os.environ["SAUCE_APP"]
opts.auto_grant_permissions = True  # runtime permissions only
opts.set_capability("sauce:options", {
    "username": user, "accessKey": key,
    "name": "UrgentCall deep smoke",
    "recordDeviceVitals": True,
})
driver = webdriver.Remote(
    f"https://ondemand.{region}.saucelabs.com:443/wd/hub", options=opts)
try:
    time.sleep(3)
    src = driver.page_source
    for text in ["Set up UrgentCall", "App language", "Start"]:
        print(text, "FOUND" if text in src else "missing")
    # Allowlisted shell only on Sauce public devices:
    for cmd in ["getprop ro.build.version.release",
                "dumpsys meminfo com.aistudio.urgentcallguard.k7m2px"]:
        try:
            print(cmd, "->", str(driver.execute_script(
                "mobile: shell", {"command": cmd.split()[0],
                                  "args": cmd.split()[1:]}))[:500])
        except Exception as e:
            print(cmd, "blocked:", e)
    print("log types:", driver.get_log_types() if hasattr(driver, "get_log_types") else "n/a")
finally:
    driver.quit()  # end promptly: trial minutes are limited
