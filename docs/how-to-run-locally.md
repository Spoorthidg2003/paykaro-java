# How to Run PayKaro Locally

This guide walks you through running PayKaro on your own computer — no coding experience needed.

---

## What You Need First

Before running the app, install two free tools on your computer.

| Tool | What it is | Where to get it |
| --- | --- | --- |
| **Java 21** | The language the app is written in — your computer needs it to run the app | https://adoptium.net/temurin/releases/?version=21 |
| **Maven 3.9+** | A build tool that compiles and starts the app | https://maven.apache.org/download.cgi |

You also need a **terminal** (the black text window where you type commands). On Mac it is called Terminal; on Windows it is called Command Prompt or PowerShell — both come pre-installed.

---

## Running on Mac

### Step 1 — Install Java 21

Open **Terminal** (press `Cmd + Space`, type `Terminal`, hit Enter).

The easiest way is using Homebrew (a free Mac package manager). If you do not have Homebrew yet, paste this into Terminal and press Enter:

```
/bin/bash -c "$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)"
```

Then install Java:

```
brew install openjdk@21
```

Alternatively, download the installer directly from https://adoptium.net/temurin/releases/?version=21 — pick **macOS**, download the `.pkg` file, and double-click it.

### Step 2 — Install Maven

```
brew install maven
```

Or download it from https://maven.apache.org/download.cgi — pick the **Binary zip archive**, unzip it, and follow the install instructions on that page.

### Step 3 — Check both are installed

In Terminal, run these two commands. Each should print a version number:

```
java -version
mvn -version
```

### Step 4 — Go to the project folder

```
cd ~/Downloads/paykaro-java
```

### Step 5 — Start the app

```
./run.sh
```

You will see some startup text. Wait until you see a line that says **Started PaykaroApplication** — that means it is ready. Leave this Terminal window open while you use the app.

---

## Running on Windows

### Step 1 — Install Java 21

1. Go to https://adoptium.net/temurin/releases/?version=21
2. Pick **Windows** and download the **.msi** file
3. Double-click the downloaded file and follow the installer — click Next through all the screens and finish

### Step 2 — Install Maven

1. Go to https://maven.apache.org/download.cgi
2. Under **Files**, download the **Binary zip archive** (e.g. `apache-maven-3.9.x-bin.zip`)
3. Unzip the folder to a location like `C:\Program Files\Maven`
4. Add Maven to your PATH so Windows can find it:
   - Search for **Environment Variables** in the Start menu and open it
   - Under **System variables**, find `Path`, click **Edit**
   - Click **New** and add the path to Maven's `bin` folder, e.g. `C:\Program Files\Maven\apache-maven-3.9.9\bin`
   - Click OK on all windows

### Step 3 — Check both are installed

Open **Command Prompt** (press `Win + R`, type `cmd`, press Enter) and run:

```
java -version
mvn -version
```

Each should print a version number. If you see an error, restart your computer and try again.

### Step 4 — Go to the project folder

In Command Prompt, navigate to where you saved the project. For example:

```
cd C:\Users\YourName\Downloads\paykaro-java
```

Replace `YourName` with your actual Windows username.

### Step 5 — Start the app

The project includes a `run.bat` file for Windows. You can start the app in two ways:

**Option A — double-click** `run.bat` in File Explorer (simplest)

**Option B — from Command Prompt:**

```
run.bat
```

You will see some startup text scrolling by. Wait until you see **Started PaykaroApplication** — the app is ready. Keep this Command Prompt window open while you use the app.

---

## Open the App

Once the app is running, open any web browser (Chrome, Safari, Firefox, Edge) and go to:

```
http://localhost:8080
```

You will see the PayKaro checkout page. The app is running entirely on your computer — nothing goes to the internet.

To stop the app, go back to the terminal window and press `Ctrl + C`.

---

## Test Credentials

PayKaro uses fake data only — nothing real is charged. Use these when prompted:

### Card Payment

| Field | Value |
| --- | --- |
| Card number | `4111 1111 1111 1111` |
| Expiry | Any future date, e.g. `12/28` |
| CVV | `123` |
| Name | Anything |
| OTP (next screen) | `123456` |

For an American Express card use number `3714 496353 98431` with CVV `1234`.

### UPI Payment

| VPA (UPI ID) | Result |
| --- | --- |
| `success@upi` | Payment succeeds |
| `failure@upi` | Payment fails |
| `pending@upi` | Stays pending for a while |

### Net Banking

| Field | Value |
| --- | --- |
| Username | `testuser` |
| Password | `test123` |
