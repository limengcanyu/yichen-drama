package com.yichen.drama.wallet.reconcile.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 对账运行记录：一天一条，监控看「有没有跑、差几条」。 */
@TableName("reconcile_run")
public class ReconcileRunEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private LocalDate bizDate;
    private Integer ordersChecked;
    private Integer flowsChecked;
    private Integer accountsChecked;
    private Integer diffs;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDate getBizDate() {
        return bizDate;
    }

    public void setBizDate(LocalDate bizDate) {
        this.bizDate = bizDate;
    }

    public Integer getOrdersChecked() {
        return ordersChecked;
    }

    public void setOrdersChecked(Integer ordersChecked) {
        this.ordersChecked = ordersChecked;
    }

    public Integer getFlowsChecked() {
        return flowsChecked;
    }

    public void setFlowsChecked(Integer flowsChecked) {
        this.flowsChecked = flowsChecked;
    }

    public Integer getAccountsChecked() {
        return accountsChecked;
    }

    public void setAccountsChecked(Integer accountsChecked) {
        this.accountsChecked = accountsChecked;
    }

    public Integer getDiffs() {
        return diffs;
    }

    public void setDiffs(Integer diffs) {
        this.diffs = diffs;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(LocalDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public LocalDateTime getFinishedAt() {
        return finishedAt;
    }

    public void setFinishedAt(LocalDateTime finishedAt) {
        this.finishedAt = finishedAt;
    }
}