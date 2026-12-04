/*
 * Copyright 2018 InfAI (CC SES)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.infai.ses.senergy.operators.deduplication;

import org.infai.ses.senergy.exceptions.NoValueException;
import org.infai.ses.senergy.operators.BaseOperator;
import org.infai.ses.senergy.operators.FlexInput;
import org.infai.ses.senergy.operators.Message;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;


public class Deduplication extends BaseOperator {
    private Object value;
    // time of the input the held value came from, null if unknown
    private Instant valueTime;

    @Override
    public void run(Message message) {
        FlexInput valueInput = message.getFlexInput("value");
        try {
            final Object newValue = valueInput.getValue(Object.class);
            if (!newValue.equals(value)) {
                value = newValue;
                valueTime = parseTime(message.getInputTime().orElse(null));
                message.output("value", value);
            }
        } catch (NoValueException e) {
            e.printStackTrace();
        }
    }

    /**
     * A correction replaces the held value only if it corrects the point the value was taken from.
     * Corrections of earlier points or of points of unknown time are ignored. Nothing is sent.
     */
    @Override
    public void correct(Message message) {
        Instant time = parseTime(message.getInputTime().orElse(null));
        String info = message.getCorrectionSource().map(s -> " from " + s).orElse("") + " at " + message.getInputTime().orElse("unknown time");
        if (time == null || valueTime == null || !time.equals(valueTime)) {
            System.out.println("ignoring correction" + info + ": not the point of the held value");
            return;
        }
        if (message.isDeletion()) {
            // the deleted point was the held one; without it there is no value to compare with
            value = null;
            valueTime = null;
            System.out.println("cleared held value after deletion" + info);
            return;
        }
        try {
            value = message.getFlexInput("value").getValue(Object.class);
            System.out.println("replaced held value by correction" + info);
        } catch (NoValueException e) {
            System.out.println("ignoring correction" + info + ": no value");
        }
    }

    private static Instant parseTime(String time) {
        if (time == null) {
            return null;
        }
        try {
            return Instant.parse(time);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    @Override
    public Message configMessage(Message message) {
        message.addFlexInput("value");
        return message;
    }
}
