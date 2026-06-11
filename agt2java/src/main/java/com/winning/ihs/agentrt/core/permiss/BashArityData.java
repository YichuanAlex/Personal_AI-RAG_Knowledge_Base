package com.winning.ihs.agentrt.core.permiss;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bash 命令 arity 字典数据 — 对应 TS 端 BashArity.ts 中的 arity 表。
 * 从 BashArity.java 分离出来以保持每个文件不超过200行。
 */
class BashArityData {

    /** 构建 Bash 命令前缀 -> 参数数量的映射字典 */
    static Map<String, Integer> build() {
        Map<String, Integer> map = new LinkedHashMap<>();
        // 单参数命令（只接受1个参数）
        map.put("cat", 1);
        map.put("cd", 1);
        map.put("chmod", 1);
        map.put("chown", 1);
        map.put("cp", 1);
        map.put("echo", 1);
        map.put("env", 1);
        map.put("export", 1);
        map.put("grep", 1);
        map.put("kill", 1);
        map.put("killall", 1);
        map.put("ln", 1);
        map.put("ls", 1);
        map.put("mkdir", 1);
        map.put("mv", 1);
        map.put("ps", 1);
        map.put("pwd", 1);
        map.put("rm", 1);
        map.put("rmdir", 1);
        map.put("sleep", 1);
        map.put("source", 1);
        map.put("tail", 1);
        map.put("touch", 1);
        map.put("unset", 1);
        map.put("which", 1);
        // 多参数命令（接受2-3个参数）
        map.put("aws", 3);
        map.put("az", 3);
        map.put("bazel", 2);
        map.put("brew", 2);
        map.put("bun", 2);
        map.put("bun run", 3);
        map.put("bun x", 3);
        map.put("cargo", 2);
        map.put("cargo add", 3);
        map.put("cargo run", 3);
        map.put("cdk", 2);
        map.put("cf", 2);
        map.put("cmake", 2);
        map.put("composer", 2);
        map.put("consul", 2);
        map.put("consul kv", 3);
        map.put("crictl", 2);
        map.put("deno", 2);
        map.put("deno task", 3);
        map.put("doctl", 3);
        map.put("docker", 2);
        map.put("docker builder", 3);
        map.put("docker compose", 3);
        map.put("docker container", 3);
        map.put("docker image", 3);
        map.put("docker network", 3);
        map.put("docker volume", 3);
        map.put("eksctl", 2);
        map.put("eksctl create", 3);
        map.put("firebase", 2);
        map.put("flyctl", 2);
        map.put("gcloud", 3);
        map.put("gh", 3);
        map.put("git", 2);
        map.put("git config", 3);
        map.put("git remote", 3);
        map.put("git stash", 3);
        map.put("go", 2);
        map.put("gradle", 2);
        map.put("helm", 2);
        map.put("heroku", 2);
        map.put("hugo", 2);
        map.put("ip", 2);
        map.put("ip addr", 3);
        map.put("ip link", 3);
        map.put("ip netns", 3);
        map.put("ip route", 3);
        map.put("kind", 2);
        map.put("kind create", 3);
        map.put("kubectl", 2);
        map.put("kubectl kustomize", 3);
        map.put("kubectl rollout", 3);
        map.put("kustomize", 2);
        map.put("make", 2);
        map.put("mc", 2);
        map.put("mc admin", 3);
        map.put("minikube", 2);
        map.put("mongosh", 2);
        map.put("mysql", 2);
        map.put("mvn", 2);
        map.put("ng", 2);
        map.put("npm", 2);
        map.put("npm exec", 3);
        map.put("npm init", 3);
        map.put("npm run", 3);
        map.put("npm view", 3);
        map.put("nvm", 2);
        map.put("nx", 2);
        map.put("openssl", 2);
        map.put("openssl req", 3);
        map.put("openssl x509", 3);
        map.put("pip", 2);
        map.put("pipenv", 2);
        map.put("pnpm", 2);
        map.put("pnpm dlx", 3);
        map.put("pnpm exec", 3);
        map.put("pnpm run", 3);
        map.put("poetry", 2);
        map.put("podman", 2);
        map.put("podman container", 3);
        map.put("podman image", 3);
        map.put("psql", 2);
        map.put("pulumi", 2);
        map.put("pulumi stack", 3);
        map.put("pyenv", 2);
        map.put("python", 2);
        map.put("rake", 2);
        map.put("rbenv", 2);
        map.put("redis-cli", 2);
        map.put("rustup", 2);
        map.put("serverless", 2);
        map.put("sfdx", 3);
        map.put("skaffold", 2);
        map.put("sls", 2);
        map.put("sst", 2);
        map.put("swift", 2);
        map.put("systemctl", 2);
        map.put("terraform", 2);
        map.put("terraform workspace", 3);
        map.put("tmux", 2);
        map.put("turbo", 2);
        map.put("ufw", 2);
        map.put("vault", 2);
        map.put("vault auth", 3);
        map.put("vault kv", 3);
        map.put("vercel", 2);
        map.put("volta", 2);
        map.put("wp", 2);
        map.put("yarn", 2);
        map.put("yarn dlx", 3);
        map.put("yarn run", 3);
        return Map.copyOf(map);  // 返回不可修改的字典副本
    }
}