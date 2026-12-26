# GitHub publish checklist

## Repository details

- **Repository name:** `SecureBank`
- **Description:** Java banking simulator with a responsive web UI, atomic transfers, role-based authentication, audit logging and JDBC/MySQL persistence.
- **Topics:** `java`, `jdbc`, `mysql`, `cybersecurity`, `banking-system`, `oop`, `web-application`, `docker`
- **Website:** Add the actual Render HTTPS URL after the deployment succeeds.
- **Social preview:** Upload [social-preview.png](assets/social-preview.png) under the repository's General settings → Social preview. This is an original branding graphic, not a screenshot.

The repository README is already prepared. Do not initialize a second README on GitHub if uploading the whole project with Git commands.

## Before making the repository public

- [ ] Review the source and understand the main Java classes.
- [ ] Confirm the Git remote points to your own repository.
- [ ] Check that no real passwords, personal information, data folder, database dumps or local logs are included.
- [ ] Run the application from the repository root.
- [ ] Review the selected license (choose one yourself if desired).
- [ ] Push source and check the GitHub Actions result.
- [ ] Deploy the public demo using the [deployment guide](DEPLOYMENT.md).
- [ ] Update the README's live demo status and repository Website link only after verification.

## Add screenshots from the real application

The branding banner is included, but it is not a screenshot. Capture screenshots of the application running locally or online using fictional demo data only.

1. Run SecureBank in a browser.
2. Capture the customer dashboard, transfer form or successful transfer, and the administrator audit dashboard.
3. Save them in `docs/assets/` as `customer-dashboard.png`, `fund-transfer.png`, and `admin-audit.png`.
4. Crop away browser tabs and other private information.
5. After these files exist, add the following to the project README (don't add broken image links):

```md
## Screenshots

![Customer dashboard](docs/assets/customer-dashboard.png)
![Fund transfer](docs/assets/fund-transfer.png)
![Administrator audit dashboard](docs/assets/admin-audit.png)
```

## Make your personal GitHub profile presentable

1. Use a recognizable profile picture and a concise bio (for example, "B.Tech Cybersecurity student | Java development | Learning secure software engineering").
2. Create a separate public repository named exactly as your GitHub username, and use the provided profile README as that repository's `README.md`.
3. On your GitHub profile, select **Customize your pins** and pin SecureBank.
4. Add the actual repository and deployed demo links to the personal profile README. No fake URLs or activity statistics are needed.
