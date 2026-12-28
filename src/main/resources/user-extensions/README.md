# CoDaPack user methods

Edit menu.yaml, add scripts to Rscripts/ and help pages to Help/.
In Configuration, choose this folder and click Reload extensions after editing.
All methods automatically receive [user] in their visible names. Do not write
[user] yourself. Each id must be unique within your file; CoDaPack namespaces it
internally, so it cannot replace an installed method.

The included Group Centers example computes closed geometric means by group.
Select at least two positive numeric parts and a grouping variable. The closure
constant defaults to 100. The centres are printed and returned as a table.
Scripts define cdp_check() (NULL or an error message) and cdp_analysis() (a list
with text, dataframe, graph and new_data; optionally new_data2). Shared helpers
come from the installed CoDaPack, not this folder. The R code button includes
your method and its selected inputs, just as for installed methods.

Plot dimensions are available in inches as `PLOT_WIDTH` and `PLOT_HEIGHT`.

Use the same menu structure to add an item inside an existing submenu:

```yaml
CoDaPack Menu:
  - Data:
      - Transformation:
          - Group Centers:
              id: GroupCenters
              code: r
              script: cdp_group_center.R
              options: [groups]
              controls:
                - numeric: {name: "Closure constant", value: 100}
```

This adds Data > Transformation > Group Centers [user] without editing the
installed YAML. Matching submenu names are case-sensitive and use the full
path; new submenus are created. Installed entries keep their order and content.

Supported method fields: id, code (r), script, options, controls, testing,
textA and textB. Options: groups, 2selectors, all_variables, only_categoric.
Controls: boolean, numeric, string, select, basis, data and label. Keep controls:
[] if there are no controls. Script paths are relative to Rscripts/; each .R
script needs a same-named .yaml help page in Help/ (name and description fields).
Nested folders are allowed within Rscripts/ and Help/.

A failed validation leaves the currently loaded menus in place. On startup,
an invalid extension folder is skipped and the installed menus remain usable.
Reloading replaces the user definitions instead of adding duplicate entries.
Leave the folder field blank and apply to disable user methods.
