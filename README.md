# git module for CondationCMS

This modules provides the git integration as server module

## migration form core functionality

move git.yaml from server root rot serer root/config

## Site activation

With a CMS build that provides `SiteProvisioningExtensionPoint`, set the optional
`site` key to the site ID in each matching entry in `config/git.yaml`.

```yaml
repos:
  - name: content
    site: example
    uri: https://example.org/content.git
    folder: hosts/example
    branch: main
    cron: '0 */5 * * * ?'
    credentials:
      username: user
      password: token
```

For a public repository you can omit `credentials`. Credentials are only used
when both `username` and `password` are set. For a new site, use a
unique repository name and a folder directly under `hosts/`. The base site's
`id` must match `site`. Install required themes and modules before enabling it.

On a running server, `host list` reads the current configuration without
cloning. Run `host enable example` to clone the new site, register the
virtual host and schedule its updates. No restart is required. If a folder
already exists it must contain a working tree for the configured remote and
branch. A failed registration leaves downloaded files available for inspection.
Fix the configuration before retrying or restarting the server.

`host disable example` waits for running Git operations and prevents initial
clones, scheduled updates and manual checkouts for that site. Scheduled jobs
remain registered. Re-enabling a registered host triggers an asynchronous
update. If its folder is missing, the clone also happens only after enabling.
Entries without a site remain independent.

On a CMS build without site activation support, the module still starts and
runs all checkouts without the activation guard.

Live registration picks up additions for unregistered sites. Changes to
existing jobs, such as a different branch or cron schedule, require a restart.
Changed credentials or cron of a registered repository do not block
`host enable`, but they also take effect only after a restart.
