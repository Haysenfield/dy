#!/bin/sh
# 等最新一次 CI 跑完，把编译错误行抓出来。用法: sh tools/ci-wait.sh [min-commit]
cd /var/minis/workspace/dy || exit 1
for i in $(seq 1 30); do
  sleep 20
  curl -sL "https://github.com/Haysenfield/dy/actions" -o /tmp/acts.html
  RUN=$(rg -o 'actions/runs/[0-9]+","title":"' /tmp/acts.html | head -1 | rg -o '[0-9]+' | head -1)
  CONC=$(rg -o '"conclusion":"WORKFLOW_RUN_CONCLUSION_[A-Z]+"' /tmp/acts.html | head -1)
  echo "run=$RUN $CONC ($i)"
  case "$CONC" in
    *SUCCESS*) echo DONE_OK; exit 0 ;;
    *FAILURE*)
      curl -sL "https://github.com/Haysenfield/dy/actions/runs/$RUN" -o /tmp/run.html
      JOB=$(rg -o 'actions/runs/'$RUN'/job/[0-9]+' /tmp/run.html | head -1)
      echo "job=$JOB"
      echo DONE_FAIL; exit 1 ;;
  esac
done
echo TIMEOUT
