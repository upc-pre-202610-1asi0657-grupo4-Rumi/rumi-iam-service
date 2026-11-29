package com.rumi.iam.application;

import com.rumi.iam.domain.event.AlertContactChanged;
import com.rumi.iam.domain.event.IamEventOutbox;

import java.util.ArrayList;
import java.util.List;

class RecordingIamEventOutbox implements IamEventOutbox {

    final List<AlertContactChanged> events = new ArrayList<>();

    @Override
    public void add(AlertContactChanged event) {
        events.add(event);
    }
}
