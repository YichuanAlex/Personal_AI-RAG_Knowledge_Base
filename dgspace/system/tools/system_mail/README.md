# 系统邮件 CLI（system_mail）

用于 CliTool 流程验证的邮件工具包，暴露 `system_mail_read_email` / `system_mail_send_email`。

```bash
cd dspace/system/tools/system_mail
pip install -e .
system-mail-cli list --json
system-mail-cli run read_email --json '{"account":"coordinator","limit":5}' --json-output
system-mail-cli run send_email --json '{"account":"coordinator","to":"a@b.com","subject":"主题","body":"正文"}' --json-output
```
