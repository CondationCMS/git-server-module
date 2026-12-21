# git module for CondationCMS

This modules provides the git integration as server module

## migration form core functionality

move git.yaml from server root rot serer root/config

## Site activation

With a CMS build that provides `SiteActivationService`, set the optional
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

`host disable example` waits for running Git operations and prevents initial
clones, scheduled updates and manual checkouts for that site. Scheduled jobs
remain registered. `host enable example` triggers an asynchronous clone or
update for every matching repository. Entries without a site remain independent.
If the working tree for a whole site was missing at server startup, restart the
server after the clone to register the new virtual host.
