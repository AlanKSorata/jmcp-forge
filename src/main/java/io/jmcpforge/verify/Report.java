package io.jmcpforge.verify;

import java.util.List;

/** 一轮验收的完整结果 */
public record Report(List<Step> steps, boolean ok) {
}
