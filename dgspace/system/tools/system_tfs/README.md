# 系统 TFS CLI（system_tfs）

用于 CliTool 流程验证的 TFS 工具包，暴露名如 `system_tfs_get_work_item`（`expose.prefix: system_` + 子命令 `tfs_*`）。

```bash
cd dspace/system/tools/system_tfs
pip install -e .
system-tfs-cli list --json
system-tfs-cli run tfs_get_work_item --json '{"projectId":"mdt","workItemId":1}' --json-output
system-tfs-cli run <工具名> --json '<参数>' --json-output
```
