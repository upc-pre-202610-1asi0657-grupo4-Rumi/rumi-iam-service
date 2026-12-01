package com.rumi.iam.application;

import com.rumi.iam.domain.event.UserProfileChanged;
import com.rumi.iam.domain.event.AlertContactChanged;
import com.rumi.iam.domain.event.IamEventOutbox;

import java.util.ArrayList;
import java.util.List;

public class RecordingIamEventOutbox implements IamEventOutbox {

    final List<AlertContactChanged> events = new ArrayList<>();
    public final List<UserProfileChanged> profiles = new ArrayList<>();

    @Override
    public void add(AlertContactChanged event) {
        events.add(event);
    }

    @Override
    public void add(UserProfileChanged event) {
        profiles.add(event);
    }
}
