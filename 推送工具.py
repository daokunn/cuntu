#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
寸图 · 专业推送工具
通过 GitHub REST API 一次性推送完整仓库（含二进制图标与 release APK），并创建 GitHub Release。
用法：
    python 推送工具.py <TOKEN>
或先设置环境变量 GITHUB_TOKEN 再运行。
"""
import os
import sys
import json
import base64
import subprocess
import urllib.request
import urllib.error

TOKEN = os.environ.get("GITHUB_TOKEN") or (sys.argv[1] if len(sys.argv) > 1 else None)
OWNER = "daokunn"
REPO = "cuntu"
BRANCH = "main"
TAG = "v1.1.0"
API = "https://api.github.com"
UPLOADS = "https://uploads.github.com"

if not TOKEN:
    print("错误：未提供令牌。用法：python 推送工具.py <TOKEN>")
    sys.exit(1)


def api(method, path, data=None, host=API, raw=False, content_type=None):
    url = host + path
    headers = {
        "Accept": "application/vnd.github+json",
        "Authorization": "Bearer " + TOKEN,
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "cuntu-push",
    }
    body = None
    if data is not None:
        if raw:
            body = data
        else:
            body = json.dumps(data).encode("utf-8")
        headers["Content-Type"] = content_type or "application/json"
    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            text = resp.read().decode("utf-8")
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", errors="replace")
        print("  HTTP %d %s %s -> %s" % (e.code, method, path, detail[:200]))
        return None


def tracked_files():
    out = subprocess.check_output(["git", "ls-files", "-z"])
    result = []
    for raw in out.split(b"\x00"):
        if not raw:
            continue
        path = raw.decode("utf-8")
        if os.path.isfile(path):
            result.append(path)
    return result


def main():
    print("仓库: %s/%s  分支: %s" % (OWNER, REPO, BRANCH))

    info = api("GET", "/repos/%s/%s" % (OWNER, REPO))
    if info is None:
        print("无法访问仓库，请检查令牌权限（需 repo 勾选）")
        sys.exit(1)
    default_branch = info.get("default_branch", BRANCH)
    print("默认分支:", default_branch)

    files = tracked_files()
    print("待推送文件: %d 个" % len(files))

    # 空仓库无法用底层 git API 写对象，需先用 contents API 建立首个提交与分支
    ref = api("GET", "/repos/%s/%s/git/ref/heads/%s" % (OWNER, REPO, BRANCH))
    if ref is None:
        print("[0/4] 初始化空仓库（创建首个提交）...")
        if os.path.isfile("README.md"):
            with open("README.md", "rb") as fh:
                init_content = fh.read()
        else:
            init_content = b"# cuntu\n"
        init = api("PUT", "/repos/%s/%s/contents/README.md" % (OWNER, REPO), {
            "message": "chore: initialize repository",
            "content": base64.b64encode(init_content).decode("ascii"),
            "branch": BRANCH,
        })
        if init is None:
            print("初始化仓库失败，无法继续")
            sys.exit(1)
        ref = api("GET", "/repos/%s/%s/git/ref/heads/%s" % (OWNER, REPO, BRANCH))
        print("  首个提交已建立，分支:", BRANCH)

    print("[1/4] 创建文件 blob ...")
    tree_entries = []
    for i, path in enumerate(files, 1):
        with open(path, "rb") as fh:
            content = fh.read()
        is_bin = content.startswith(b"\x89PNG") or content.startswith(b"\xff\xd8") \
            or content.startswith(b"GIF8") or b"\x00" in content[:512]
        sha = api("POST", "/repos/%s/%s/git/blobs" % (OWNER, REPO), {
            "content": base64.b64encode(content).decode("ascii"),
            "encoding": "base64",
        })
        if sha is None:
            print("  跳过失败:", path)
            continue
        tree_entries.append({
            "path": path.replace(os.sep, "/"),
            "mode": "100644",
            "type": "blob",
            "sha": sha["sha"],
        })
        if i % 10 == 0 or i == len(files):
            print("  已处理 %d/%d" % (i, len(files)))

    print("[2/4] 创建 tree ...")
    tree = api("POST", "/repos/%s/%s/git/trees" % (OWNER, REPO), {
        "base_tree": None,
        "tree": tree_entries,
    })
    if tree is None:
        print("创建 tree 失败")
        sys.exit(1)

    print("[3/4] 创建 commit ...")
    parents = []
    ref = api("GET", "/repos/%s/%s/git/ref/heads/%s" % (OWNER, REPO, BRANCH))
    if ref and ref.get("object"):
        parents = [ref["object"]["sha"]]
    commit = api("POST", "/repos/%s/%s/git/commits" % (OWNER, REPO), {
        "message": "feat: 寸图 1.1.0 - 手机版与网页版完整源码、统一品牌图标及 release APK",
        "tree": tree["sha"],
        "parents": parents,
    })
    if commit is None:
        print("创建 commit 失败")
        sys.exit(1)

    print("[4/4] 更新分支引用 ...")
    if ref:
        upd = api("PATCH", "/repos/%s/%s/git/refs/heads/%s" % (OWNER, REPO, BRANCH),
                  {"sha": commit["sha"], "force": False})
    else:
        upd = api("POST", "/repos/%s/%s/git/refs" % (OWNER, REPO),
                  {"ref": "refs/heads/" + BRANCH, "sha": commit["sha"]})
    if upd is None:
        print("更新分支失败")
        sys.exit(1)

    print("源码推送完成: https://github.com/%s/%s" % (OWNER, REPO))

    print("[Release] 创建 %s ..." % TAG)
    existing = api("GET", "/repos/%s/%s/releases/tags/%s" % (OWNER, REPO, TAG))
    release = existing
    if release is None or "id" not in release:
        changelog = ""
        if os.path.isfile("CHANGELOG.md"):
            with open("CHANGELOG.md", "r", encoding="utf-8") as fh:
                changelog = fh.read()
        release = api("POST", "/repos/%s/%s/releases" % (OWNER, REPO), {
            "tag_name": TAG,
            "name": "寸图 1.1.0",
            "body": changelog or "手机版与跨平台网页版，统一品牌图标。",
            "draft": False,
            "prerelease": False,
        })
    if release and release.get("id"):
        apk = "app/release/app-release.apk"
        if os.path.isfile(apk):
            print("  上传 app-release.apk ...")
            with open(apk, "rb") as fh:
                api("POST", "/repos/%s/%s/releases/%d/assets?name=%s" % (
                    OWNER, REPO, release["id"], "cuntu-v1.1.0.apk"),
                    fh.read(), host=UPLOADS,
                    content_type="application/vnd.android.package-archive")
        print("Release 完成:", release.get("html_url"))
    print("全部完成。")


if __name__ == "__main__":
    main()
