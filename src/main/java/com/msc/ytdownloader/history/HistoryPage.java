package com.msc.ytdownloader.history;

import java.util.List;

public record HistoryPage(List<HistoryView> items, boolean hasMore) {
}
